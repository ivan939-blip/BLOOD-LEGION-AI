#!/usr/bin/env bash
set -euo pipefail

# Linux with an NVIDIA GPU and a compatible CUDA driver.
# Use a user-owned directory and run as an unprivileged user.
root="${BLOOD_LEGION_SERVER_DIR:-$PWD/blood-legion-runtime}"
origin='https://blood-legion-studio.stirringtuna64.chatgpt.site'
source_dir="$root/ComfyUI"
python="$root/venv/bin/python"

download_model() {
    local repo="$1" remote_path="$2" category="$3" filename
    filename="${remote_path##*/}"
    local folder="$source_dir/models/$category"
    local destination="$folder/$filename"
    mkdir -p "$folder"
    if [[ -s "$destination" ]]; then
        return
    fi
    printf 'Завантажую %s\n' "$filename"
    curl --fail --location --retry 3 --continue-at - \
        --output "$destination.part" "https://huggingface.co/Comfy-Org/$repo/resolve/main/$remote_path"
    mv -- "$destination.part" "$destination"
}

install_server() {
    command -v git >/dev/null
    command -v curl >/dev/null
    command -v ffmpeg >/dev/null
    nvidia-smi -L
    mkdir -p "$root"
    if [[ ! -d "$source_dir/.git" ]]; then
        git clone --depth 1 https://github.com/Comfy-Org/ComfyUI.git "$source_dir"
    fi
    if [[ ! -x "$python" ]]; then
        python3 -m venv "$root/venv"
    fi
    "$python" -m pip install torch torchvision torchaudio --index-url https://download.pytorch.org/whl/cu128
    "$python" -m pip install -r "$source_dir/requirements.txt"
    "$python" -c 'import torch; assert torch.cuda.is_available(), "ComfyUI requires an available CUDA GPU"'

    download_model Wan-2.1 split_files/diffusion_models/wan2.1_t2v_1.3B_fp16.safetensors diffusion_models
    download_model Wan-2.1 split_files/text_encoders/umt5_xxl_fp8_e4m3fn_scaled.safetensors text_encoders
    download_model Wan-2.1 split_files/vae/wan_2.1_vae.safetensors vae
    download_model Z-Image-Turbo split_files/diffusion_models/z_image_turbo_bf16.safetensors diffusion_models
    download_model Z-Image-Turbo split_files/text_encoders/qwen_3_4b.safetensors text_encoders
    download_model Z-Image-Turbo split_files/vae/ae.safetensors vae
    download_model ACE-Step-1.5 checkpoints/ace_step_1.5_turbo_aio.safetensors checkpoints
    git -C "$source_dir" rev-parse HEAD
    printf 'Моделі встановлено. Запусти: bash %s run\n' "$0"
}

case "${1:-}" in
    install)
        install_server
        ;;
    run)
        if [[ ! -x "$python" || ! -f "$source_dir/main.py" ]]; then
            printf 'Спочатку виконай install.\n' >&2
            exit 1
        fi
        exec "$python" "$source_dir/main.py" --listen 127.0.0.1 --port 8188 \
            --enable-cors-header "$origin"
        ;;
    *)
        printf 'Використання: bash %s install | run\n' "$0" >&2
        exit 2
        ;;
esac
