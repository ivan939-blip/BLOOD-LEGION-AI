import logging
import secrets
import time
from pathlib import Path
from tempfile import mkdtemp

import gradio as gr
import spaces
import torch
from diffusers import AutoencoderKLWan, WanPipeline
from diffusers.utils import export_to_video

MODEL = "Wan-AI/Wan2.1-T2V-1.3B-Diffusers"
OUTPUT = Path(mkdtemp(prefix="blood-legion-"))
SIZES = {"16:9": (832, 480), "9:16": (480, 832)}
FPS = 16
logging.basicConfig(level=logging.INFO)

logging.info("Loading %s", MODEL)
vae = AutoencoderKLWan.from_pretrained(MODEL, subfolder="vae", torch_dtype=torch.float32)
pipe = WanPipeline.from_pretrained(MODEL, vae=vae, torch_dtype=torch.bfloat16)
pipe.vae.enable_tiling()


@spaces.GPU(duration=120)
@torch.inference_mode()
def render(prompt, width, height, frames, seed):
    if not torch.cuda.is_available():
        raise gr.Error("Для генерації потрібен ZeroGPU у налаштуваннях Space.")
    pipe.to("cuda")
    video = pipe(
        prompt=prompt,
        width=width,
        height=height,
        num_frames=frames,
        num_inference_steps=30,
        guidance_scale=6.0,
        generator=torch.Generator(device="cuda").manual_seed(seed),
    ).frames[0]
    return video


def generate(prompt, aspect, length):
    prompt = prompt.strip()
    if not 1 <= len(prompt) <= 1200:
        raise gr.Error("Введи опис від 1 до 1200 символів.")
    if aspect not in SIZES or length not in ("2 с", "4 с"):
        raise gr.Error("Вибери доступний формат і тривалість.")
    for expired in OUTPUT.glob("blood-legion-*.mp4"):
        if time.time() - expired.stat().st_mtime > 3600:
            expired.unlink(missing_ok=True)
    width, height = SIZES[aspect]
    frames = 33 if length == "2 с" else 65
    seed = secrets.randbits(32)
    video = render(prompt, width, height, frames, seed)
    path = OUTPUT / f"blood-legion-{secrets.token_hex(12)}.mp4"
    try:
        export_to_video(video, str(path), fps=FPS)
    except Exception:
        path.unlink(missing_ok=True)
        raise
    return str(path)


with gr.Blocks(theme=gr.themes.Base(primary_hue="red"), delete_cache=(900, 3600),
               title="BLOOD LEGION AI") as demo:
    gr.Markdown("# BLOOD LEGION AI\nГенерація відео з тексту · Wan 2.1 · 480p")
    prompt = gr.Textbox(label="Опис сцени", lines=4, max_lines=8,
                        placeholder="Двоє перевертнів стоять під багряним місяцем. Камера повільно наближається.")
    with gr.Row():
        aspect = gr.Dropdown(list(SIZES), value="16:9", label="Формат кадру")
        length = gr.Dropdown(["2 с", "4 с"], value="2 с", label="Тривалість")
    button = gr.Button("Створити відео", variant="primary")
    video = gr.Video(label="Згенероване відео", format="mp4", interactive=False,
                     show_download_button=True)
    button.click(generate, inputs=[prompt, aspect, length], outputs=video,
                 api_name="generate", concurrency_limit=1)


if __name__ == "__main__":
    demo.queue(max_size=8).launch(allowed_paths=[str(OUTPUT)])
