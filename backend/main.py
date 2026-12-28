import asyncio
import json
import os
import random
import shutil
import sqlite3
import subprocess
import threading
import time
import uuid
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path

import requests
from fastapi import Depends, FastAPI, Header, HTTPException, Query
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse
from PIL import Image, ImageDraw
from pydantic import BaseModel, Field

BASE_DIR = Path(__file__).resolve().parent
OUTPUT_DIR = BASE_DIR / "outputs"
AMBIENT_DIR = BASE_DIR / "assets" / "ambient"
WORKFLOW_DIR = BASE_DIR / "workflows"
DB_PATH = BASE_DIR / "heider_jobs.db"

for folder in (OUTPUT_DIR, AMBIENT_DIR, WORKFLOW_DIR):
    folder.mkdir(parents=True, exist_ok=True)

ENGINE_MODE = os.getenv("ENGINE_MODE", "demo").strip().lower()
COMFY_URL = os.getenv("COMFY_URL", "http://127.0.0.1:8188").rstrip("/")
HEIDER_API_KEY = os.getenv("HEIDER_API_KEY", "").strip()

# SOPORTE DE TODOS LOS FORMATOS SOLICITADOS
RESOLUCIONES = {
    "9:16": (720, 1280),
    "3:4": (896, 1184),
    "4:5": (896, 1120),
    "1:1": (1024, 1024),
    "16:9": (1280, 720),
    "2:3": (800, 1200),
}

REFORZADOR_NATURAL = (
    "fotografia realista cotidiana tomada con telefono celular sin editar, "
    "luz natural suave y equilibrada, colores autenticos y discretos, "
    "balance de blancos neutro, textura real, profundidad natural"
)

NEGATIVO_NATURAL = (
    "filtro amarillo, tono dorado excesivo, filtro calido, hdr exagerado, "
    "sobresaturado, colores neon, brillo artificial, iluminacion de estudio, "
    "estilo energico recargado, cgi, render 3d, pintura digital, ilustracion, "
    "piel plastica, marca de agua, texto, bordes deformes"
)

db_lock = threading.Lock()
conn = sqlite3.connect(DB_PATH, check_same_thread=False)
conn.row_factory = sqlite3.Row


def init_db() -> None:
    with db_lock:
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS jobs (
                job_id TEXT PRIMARY KEY,
                prompt TEXT NOT NULL,
                ratio TEXT NOT NULL,
                audio_modo TEXT NOT NULL,
                estilo_natural INTEGER NOT NULL,
                estado TEXT NOT NULL,
                estado_texto TEXT NOT NULL,
                progreso INTEGER NOT NULL,
                imagen_url TEXT,
                video_url TEXT,
                error_msg TEXT,
                engine_mode TEXT NOT NULL,
                created_at TEXT NOT NULL
            )
            """
        )
        conn.commit()


def guardar_job(data: dict) -> None:
    with db_lock:
        conn.execute(
            """
            INSERT INTO jobs (
                job_id, prompt, ratio, audio_modo, estilo_natural,
                estado, estado_texto, progreso, imagen_url, video_url,
                error_msg, engine_mode, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                data["job_id"],
                data["prompt"],
                data["ratio"],
                data["audio_modo"],
                1 if data["estilo_natural"] else 0,
                data["estado"],
                data["estado_texto"],
                data["progreso"],
                data.get("imagen_url"),
                data.get("video_url"),
                data.get("error_msg"),
                data["engine_mode"],
                data["created_at"],
            ),
        )
        conn.commit()


def actualizar_job(job_id: str, **campos) -> None:
    if not campos:
        return
    cols = ", ".join(f"{k} = ?" for k in campos.keys())
    vals = list(campos.values()) + [job_id]
    with db_lock:
        conn.execute(f"UPDATE jobs SET {cols} WHERE job_id = ?", vals)
        conn.commit()


def row_a_dict(row: sqlite3.Row) -> dict:
    d = dict(row)
    d["estilo_natural"] = bool(d["estilo_natural"])
    return d


@asynccontextmanager
async def lifespan(_: FastAPI):
    init_db()
    yield
    conn.close()


app = FastAPI(title="HEIDER AI CREATOR Backend (Todos los Formatos)", lifespan=lifespan)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)


def verificar_clave(
    x_heider_key: str | None = Header(default=None),
    k: str | None = Query(default=None),
) -> None:
    if not HEIDER_API_KEY:
        return
    if x_heider_key == HEIDER_API_KEY or k == HEIDER_API_KEY:
        return
    raise HTTPException(status_code=401, detail="Clave inválida")


class DualGenerationRequest(BaseModel):
    prompt: str = Field(..., min_length=3, max_length=600)
    ratio: str = Field(default="9:16")
    audio_modo: str = Field(default="ambiente")
    estilo_natural: bool = Field(default=True)


def elegir_audio_ambiente(prompt: str) -> Path | None:
    archivos = [
        p for p in AMBIENT_DIR.iterdir()
        if p.is_file() and p.suffix.lower() in {".mp3", ".wav", ".m4a", ".ogg"}
    ]
    if not archivos:
        return None
    p_low = prompt.lower()
    mapa = {
        "lluvia": ["lluvia", "agua", "tormenta", "gota"],
        "agua": ["rio", "arroyo", "mar", "cascada", "agua"],
        "viento": ["viento", "bosque", "arbol", "naturaleza", "ave", "pajaro"],
        "pasos": ["caminar", "calle", "camino", "pasos"],
    }
    for clave, palabras in mapa.items():
        if any(w in p_low for w in palabras):
            for f in archivos:
                if clave in f.name.lower():
                    return f
    return archivos[0]


def extraer_ultimo_fotograma(clip_path: Path, frame_out: Path) -> None:
    subprocess.run(
        [
            "ffmpeg", "-y",
            "-sseof", "-0.1",
            "-i", str(clip_path),
            "-frames:v", "1",
            "-q:v", "2",
            str(frame_out),
        ],
        check=True,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )


def concatenar_15s(clips: list[Path], audio_modo: str, prompt: str, salida: Path) -> None:
    lista = salida.parent / "lista_clips.txt"
    lista.write_text("\n".join(f"file '{c.resolve()}'" for c in clips), encoding="utf-8")

    cmd = ["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", str(lista)]
    audio_path = elegir_audio_ambiente(prompt) if audio_modo == "ambiente" else None

    if audio_path is not None:
        cmd += [
            "-stream_loop", "-1", "-i", str(audio_path),
            "-map", "0:v:0", "-map", "1:a:0",
            "-c:v", "libx264", "-preset", "fast", "-crf", "20", "-pix_fmt", "yuv420p",
            "-c:a", "aac", "-b:a", "128k",
            "-shortest",
        ]
    else:
        cmd += [
            "-c:v", "libx264", "-preset", "fast", "-crf", "20", "-pix_fmt", "yuv420p",
            "-an",
        ]

    cmd += ["-t", "15", "-movflags", "+faststart", str(salida)]
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def generar_imagen_demo(prompt: str, ratio: str, salida: Path) -> None:
    w, h = RESOLUCIONES.get(ratio, RESOLUCIONES["9:16"])
    img = Image.new("RGB", (w, h), (19, 32, 59))
    draw = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(h - 1, 1)
        r = int(18 + 20 * t)
        g = int(32 + 34 * t)
        b = int(52 + 42 * t)
        draw.line([(0, y), (w, y)], fill=(r, g, b))
    draw.rectangle([(36, 36), (w - 36, h - 36)], outline=(100, 181, 246), width=3)
    draw.text((60, 72), f"HEIDER AI - MODO DEMO", fill=(255, 255, 255))
    draw.text((60, 110), f"Formato: {ratio} ({w}x{h})", fill=(176, 196, 222))
    linea = prompt[:55] + ("..." if len(prompt) > 55 else "")
    draw.text((60, h // 2), linea, fill=(255, 255, 255))
    img.save(salida, "PNG")


def generar_clip_demo_5s(img_path: Path, tramo: int, ratio: str, salida: Path) -> None:
    w, h = RESOLUCIONES.get(ratio, RESOLUCIONES["9:16"])
    zoom = f"scale={w}:{h},crop={w}:{h}"
    subprocess.run(
        [
            "ffmpeg", "-y",
            "-loop", "1", "-i", str(img_path),
            "-t", "5",
            "-vf", zoom,
            "-r", "24",
            "-c:v", "libx264", "-preset", "ultrafast", "-crf", "24", "-pix_fmt", "yuv420p",
            str(salida),
        ],
        check=True,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )


def _esperar_comfy(prompt_id: str, destino: Path, extensiones: set[str], timeout_s: int = 600) -> None:
    inicio = time.time()
    while time.time() - inicio < timeout_s:
        r = requests.get(f"{COMFY_URL}/history/{prompt_id}", timeout=20)
        r.raise_for_status()
        data = r.json()
        if prompt_id in data:
            outputs = data[prompt_id].get("outputs", {})
            for node_out in outputs.values():
                for key in ("images", "videos", "gifs"):
                    for item in node_out.get(key, []):
                        fname = item.get("filename", "")
                        if any(fname.lower().endswith(ext) for ext in extensiones):
                            params = {
                                "filename": fname,
                                "subfolder": item.get("subfolder", ""),
                                "type": item.get("type", "output"),
                            }
                            dl = requests.get(f"{COMFY_URL}/view", params=params, timeout=60)
                            dl.raise_for_status()
                            destino.write_bytes(dl.content)
                            return
            raise RuntimeError("ComfyUI terminó sin archivo de salida compatible")
        time.sleep(2)
    raise TimeoutError("Tiempo de espera agotado en ComfyUI")


def _subir_imagen_comfy(img_path: Path) -> str:
    with img_path.open("rb") as f:
        r = requests.post(
            f"{COMFY_URL}/upload/image",
            files={"image": (img_path.name, f, "image/png")},
            timeout=30,
        )
    r.raise_for_status()
    return r.json()["name"]


def _reemplazar_placeholders(obj, mapa: dict):
    if isinstance(obj, dict):
        return {k: _reemplazar_placeholders(v, mapa) for k, v in obj.items()}
    if isinstance(obj, list):
        return [_reemplazar_placeholders(x, mapa) for x in obj]
    if isinstance(obj, str) and obj in mapa:
        return mapa[obj]
    return obj


def generar_imagen_comfy(prompt_pos: str, prompt_neg: str, ratio: str, salida: Path) -> None:
    wf_path = WORKFLOW_DIR / "image_api.json"
    if not wf_path.exists():
        raise FileNotFoundError(
            "Falta backend/workflows/image_api.json (exporta tu flujo en modo API desde ComfyUI)"
        )
    w, h = RESOLUCIONES.get(ratio, RESOLUCIONES["9:16"])
    wf = json.loads(wf_path.read_text(encoding="utf-8"))
    wf = _reemplazar_placeholders(
        wf,
        {
            "__PROMPT__": prompt_pos,
            "__NEGATIVE__": prompt_neg,
            "__WIDTH__": w,
            "__HEIGHT__": h,
            "__SEED__": random.randint(1, 2_147_483_647),
        },
    )
    r = requests.post(f"{COMFY_URL}/prompt", json={"prompt": wf}, timeout=30)
    r.raise_for_status()
    _esperar_comfy(r.json()["prompt_id"], salida, {".png", ".jpg", ".jpeg", ".webp"})


def generar_clip_comfy_5s(img_path: Path, prompt_pos: str, prompt_neg: str, ratio: str, salida: Path) -> None:
    wf_path = WORKFLOW_DIR / "video_i2v_api.json"
    if not wf_path.exists():
        raise FileNotFoundError(
            "Falta backend/workflows/video_i2v_api.json (exporta tu flujo I2V de 5 s en modo API desde ComfyUI)"
        )
    w, h = RESOLUCIONES.get(ratio, RESOLUCIONES["9:16"])
    uploaded_name = _subir_imagen_comfy(img_path)
    wf = json.loads(wf_path.read_text(encoding="utf-8"))
    wf = _reemplazar_placeholders(
        wf,
        {
            "__IMAGE_NAME__": uploaded_name,
            "__PROMPT__": prompt_pos,
            "__NEGATIVE__": prompt_neg,
            "__WIDTH__": w,
            "__HEIGHT__": h,
            "__SEED__": random.randint(1, 2_147_483_647),
        },
    )
    r = requests.post(f"{COMFY_URL}/prompt", json={"prompt": wf}, timeout=30)
    r.raise_for_status()
    _esperar_comfy(r.json()["prompt_id"], salida, {".mp4", ".webm"})


def ejecutar_pipeline_sync(job_id: str, prompt: str, ratio: str, audio_modo: str, estilo_natural: bool) -> None:
    job_dir = OUTPUT_DIR / job_id
    job_dir.mkdir(parents=True, exist_ok=True)
    img_path = job_dir / "imagen.png"
    video_final = job_dir / "video_15s.mp4"

    prompt_pos = f"{prompt.strip()}, {REFORZADOR_NATURAL}" if estilo_natural else prompt.strip()
    prompt_neg = NEGATIVO_NATURAL if estilo_natural else ""

    try:
        actualizar_job(job_id, estado="generando_imagen", estado_texto="Creando imagen base...", progreso=15)
        if ENGINE_MODE == "comfyui":
            generar_imagen_comfy(prompt_pos, prompt_neg, ratio, img_path)
        else:
            generar_imagen_demo(prompt, ratio, img_path)

        actualizar_job(
            job_id,
            estado="imagen_lista",
            estado_texto="Imagen lista · Clip 1/3...",
            progreso=30,
            imagen_url=f"/files/{job_id}/imagen.png",
        )

        clips: list[Path] = []
        frame_actual = img_path
        for tramo in range(1, 4):
            progreso = 30 + (tramo - 1) * 20
            actualizar_job(
                job_id,
                estado=f"clip_{tramo}",
                estado_texto=f"Generando clip {tramo}/3...",
                progreso=progreso,
            )
            clip_path = job_dir / f"clip_{tramo}.mp4"
            if ENGINE_MODE == "comfyui":
                generar_clip_comfy_5s(frame_actual, prompt_pos, prompt_neg, ratio, clip_path)
            else:
                generar_clip_demo_5s(frame_actual, tramo, ratio, clip_path)
            clips.append(clip_path)

            if tramo < 3:
                frame_siguiente = job_dir / f"frame_{tramo}.jpg"
                extraer_ultimo_fotograma(clip_path, frame_siguiente)
                frame_actual = frame_siguiente

        actualizar_job(job_id, estado="uniendo", estado_texto="Uniendo 15 s con FFmpeg...", progreso=92)
        concatenar_15s(clips, audio_modo, prompt, video_final)

        texto_final = f"Listo (15s · {ratio})"
        actualizar_job(
            job_id,
            estado="completado",
            estado_texto=texto_final,
            progreso=100,
            video_url=f"/files/{job_id}/video_15s.mp4",
        )
    except Exception as e:
        actualizar_job(
            job_id,
            estado="error",
            estado_texto="Error en generación",
            error_msg=str(e),
        )


@app.get("/api/v1/health")
def health():
    return {
        "ok": True,
        "modo": "ilimitado_sin_planes",
        "engine_mode": ENGINE_MODE,
        "ffmpeg_ok": shutil.which("ffmpeg") is not None,
    }


@app.post("/api/v1/generar-dual", dependencies=[Depends(verificar_clave)])
async def generar_dual(req: DualGenerationRequest):
    if req.ratio not in RESOLUCIONES:
        raise HTTPException(status_code=400, detail="Relación de aspecto no soportada")
    if req.audio_modo not in {"ambiente", "sin_audio", "voz"}:
        raise HTTPException(status_code=400, detail="Modo de audio no válido")

    job_id = uuid.uuid4().hex[:12]
    ahora = datetime.now(timezone.utc).isoformat()
    guardar_job(
        {
            "job_id": job_id,
            "prompt": req.prompt.strip(),
            "ratio": req.ratio,
            "audio_modo": req.audio_modo,
            "estilo_natural": req.estilo_natural,
            "estado": "en_cola",
            "estado_texto": "En cola...",
            "progreso": 5,
            "engine_mode": ENGINE_MODE,
            "created_at": ahora,
        }
    )

    asyncio.create_task(
        asyncio.to_thread(
            ejecutar_pipeline_sync,
            job_id,
            req.prompt,
            req.ratio,
            req.audio_modo,
            req.estilo_natural,
        )
    )
    return {
        "job_id": job_id,
        "estado": "en_cola",
        "mensaje": f"Generando imagen base + video 15s formato {req.ratio}",
    }


@app.get("/api/v1/jobs", dependencies=[Depends(verificar_clave)])
def listar_jobs():
    with db_lock:
        rows = conn.execute("SELECT * FROM jobs ORDER BY created_at DESC LIMIT 200").fetchall()
    return {"jobs": [row_a_dict(r) for r in rows]}


@app.get("/api/v1/jobs/{job_id}", dependencies=[Depends(verificar_clave)])
def obtener_job(job_id: str):
    with db_lock:
        row = conn.execute("SELECT * FROM jobs WHERE job_id = ?", (job_id,)).fetchone()
    if not row:
        raise HTTPException(status_code=404, detail="Trabajo no encontrado")
    return row_a_dict(row)


@app.delete("/api/v1/jobs/{job_id}", dependencies=[Depends(verificar_clave)])
def borrar_job(job_id: str):
    with db_lock:
        conn.execute("DELETE FROM jobs WHERE job_id = ?", (job_id,))
        conn.commit()
    job_dir = OUTPUT_DIR / job_id
    if job_dir.exists() and job_dir.parent == OUTPUT_DIR:
        shutil.rmtree(job_dir, ignore_errors=True)
    return {"ok": True}


@app.get("/files/{job_id}/{filename}", dependencies=[Depends(verificar_clave)])
def servir_archivo(job_id: str, filename: str):
    seguro = (OUTPUT_DIR / job_id / filename).resolve()
    if OUTPUT_DIR.resolve() not in seguro.parents or not seguro.is_file():
        raise HTTPException(status_code=404, detail="Archivo no encontrado")
    return FileResponse(seguro)
