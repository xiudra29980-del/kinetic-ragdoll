#!/usr/bin/env python3
"""
Kinetic Ragdoll - Modrinth High-Quality / Small-Size GIF Maker
Uses two-pass ffmpeg palettegen (stats_mode=diff) + LZW rectangle optimization,
with automatic < 4.8 MiB Modrinth gallery size fitting and macOS window-bar crop.
"""
import os
import shutil
import subprocess
import sys
import tempfile
import threading
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

MODRINTH_MAX_BYTES = int(4.80 * 1024 * 1024)


def find_ffmpeg() -> str | None:
    for cand in ("/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg", shutil.which("ffmpeg")):
        if cand and os.path.isfile(cand) and os.access(cand, os.X_OK):
            return cand
    return None


def find_ffprobe() -> str | None:
    for cand in ("/opt/homebrew/bin/ffprobe", "/usr/local/bin/ffprobe", shutil.which("ffprobe")):
        if cand and os.path.isfile(cand) and os.access(cand, os.X_OK):
            return cand
    return None


PRESETS = {
    "Modrinth 自动达标 (<= 4.8 MB · 无抖动高清推荐)": "auto_modrinth",
    "标准高清 (960px · 25fps · 无抖动极小体积)": [(960, 25, 192, "none")],
    "流畅高帧 (854px · 35fps · 适合爆炸/快动作)": [(854, 35, 192, "none")],
    "紧凑轻量 (768px · 20fps · 适合 6~8 秒片段)": [(768, 20, 128, "none")],
}

AUTO_MODRINTH_TIERS = [
    (960, 25, 192, "none"),
    (854, 22, 160, "none"),
    (768, 20, 128, "none"),
    (680, 18, 112, "none"),
    (600, 15, 96, "none"),
]


def _run_ffmpeg_gif(
    input_path: str,
    output_path: str,
    width: int,
    fps: int,
    max_colors: int,
    dither: str,
    crop_top_px: int,
    start_sec: str,
    end_sec: str,
    ffmpeg_bin: str,
) -> tuple[bool, str]:
    trim_args = []
    if start_sec.strip():
        trim_args += ["-ss", start_sec.strip()]
    if end_sec.strip():
        trim_args += ["-to", end_sec.strip()]

    crop_filter = f"crop=in_w:in_h-{crop_top_px}:0:{crop_top_px}," if crop_top_px > 0 else ""
    vf_base = f"{crop_filter}fps={fps},scale={width}:-2:flags=lanczos"
    dither_part = "dither=none" if dither == "none" else f"dither={dither}"

    with tempfile.TemporaryDirectory() as tmpdir:
        palette_path = os.path.join(tmpdir, "palette.png")
        vf_pal = f"{vf_base},palettegen=max_colors={max_colors}:stats_mode=diff"
        vf_use = f"{vf_base}[x];[x][1:v]paletteuse={dither_part}:diff_mode=rectangle"

        r1 = subprocess.run([ffmpeg_bin, "-y", *trim_args, "-i", input_path, "-vf", vf_pal, palette_path], capture_output=True, text=True)
        if r1.returncode != 0:
            return False, r1.stderr[-1000:]

        r2 = subprocess.run([ffmpeg_bin, "-y", *trim_args, "-i", input_path, "-i", palette_path, "-lavfi", vf_use, output_path], capture_output=True, text=True)
        if r2.returncode != 0:
            return False, r2.stderr[-1000:]
    return True, ""


def convert_to_gif(
    input_path: str,
    output_path: str,
    preset_key: str,
    crop_top_px: int,
    start_sec: str,
    end_sec: str,
    ffmpeg_bin: str,
) -> tuple[bool, str]:
    spec = PRESETS[preset_key]
    tiers = AUTO_MODRINTH_TIERS if spec == "auto_modrinth" else spec

    used_tier = tiers[-1]
    for tier in tiers:
        width, fps, max_colors, dither = tier
        ok, err = _run_ffmpeg_gif(input_path, output_path, width, fps, max_colors, dither, crop_top_px, start_sec, end_sec, ffmpeg_bin)
        if not ok:
            return False, err
        used_tier = tier
        sz = os.path.getsize(output_path)
        if spec != "auto_modrinth" or sz <= MODRINTH_MAX_BYTES:
            break

    sz = os.path.getsize(output_path)
    size_kb = sz / 1024.0
    size_str = f"{size_kb / 1024.0:.2f} MB" if size_kb >= 1024.0 else f"{size_kb:.1f} KB"
    note = f"{used_tier[0]}px / {used_tier[1]}fps"
    if sz > 5 * 1024 * 1024:
        note += " | 超过 5MB 上限，建议将裁剪时长缩到 3~4.5 秒或关闭镜头大幅晃动"
    else:
        note += " | 符合 Modrinth <5MB 要求"
    return True, f"{size_str} ({note})"


class GifMakerApp:
    def __init__(self, initial_files: list[str]):
        self.root = tk.Tk()
        self.root.title("Modrinth 高清小体积 GIF 制作器")
        self.root.geometry("640x450")
        self.root.resizable(False, False)

        self.ffmpeg_bin = find_ffmpeg()
        self.ffprobe_bin = find_ffprobe()
        self.last_output = ""

        pad = {"padx": 14, "pady": 6}
        frm = ttk.Frame(self.root, padding=14)
        frm.pack(fill=tk.BOTH, expand=True)

        ttk.Label(frm, text="Modrinth 高清低体积动图工具（自适应 <5MB 上限 + 裁黑边）", font=("PingFang SC", 14, "bold")).grid(
            row=0, column=0, columnspan=3, sticky="w", pady=(0, 8)
        )

        ttk.Label(frm, text="输入视频 (.mov / .mp4):").grid(row=1, column=0, sticky="w", **pad)
        self.in_var = tk.StringVar(value=initial_files[0] if initial_files else "")
        ttk.Entry(frm, textvariable=self.in_var, width=42).grid(row=1, column=1, sticky="ew", padx=4)
        ttk.Button(frm, text="选择文件...", command=self.pick_input).grid(row=1, column=2, padx=(4, 0))

        ttk.Label(frm, text="压缩档位:").grid(row=2, column=0, sticky="w", **pad)
        self.preset_var = tk.StringVar(value=list(PRESETS.keys())[0])
        ttk.Combobox(frm, textvariable=self.preset_var, values=list(PRESETS.keys()), state="readonly", width=42).grid(
            row=2, column=1, columnspan=2, sticky="ew", padx=4
        )

        ttk.Label(frm, text="截取开始时间 (秒, 可空):").grid(row=3, column=0, sticky="w", **pad)
        self.start_var = tk.StringVar(value="")
        ttk.Entry(frm, textvariable=self.start_var, width=16).grid(row=3, column=1, sticky="w", padx=4)

        ttk.Label(frm, text="截取结束时间 (秒, 可空):").grid(row=4, column=0, sticky="w", **pad)
        self.end_var = tk.StringVar(value="")
        ttk.Entry(frm, textvariable=self.end_var, width=16).grid(row=4, column=1, sticky="w", padx=4)

        ttk.Label(frm, text="裁掉顶部黑边 (px, 默认64):").grid(row=5, column=0, sticky="w", **pad)
        self.crop_var = tk.StringVar(value="64")
        ttk.Entry(frm, textvariable=self.crop_var, width=16).grid(row=5, column=1, sticky="w", padx=4)

        ttk.Label(
            frm,
            text="小贴士：站定机位按 F1 录 3.5~5 秒、选【Modrinth 自动达标】即可把大小自动压进 5MB 内，画面依然清晰！",
            foreground="#666666",
            wraplength=580,
        ).grid(row=6, column=0, columnspan=3, sticky="w", padx=14, pady=(2, 10))

        btn_row = ttk.Frame(frm)
        btn_row.grid(row=7, column=0, columnspan=3, pady=8)
        self.run_btn = ttk.Button(btn_row, text="开始生成高清 GIF", command=self.start_convert)
        self.run_btn.pack(side=tk.LEFT, padx=8)
        self.reveal_btn = ttk.Button(btn_row, text="在访达中显示 GIF", command=self.reveal_output, state=tk.DISABLED)
        self.reveal_btn.pack(side=tk.LEFT, padx=8)

        self.status_var = tk.StringVar(
            value="ffmpeg 就绪" if self.ffmpeg_bin else "未检测到 ffmpeg，请先运行 brew install ffmpeg"
        )
        ttk.Label(frm, textvariable=self.status_var, foreground="#0a7", wraplength=580).grid(
            row=8, column=0, columnspan=3, sticky="w", padx=14, pady=8
        )

        self.root.mainloop()

    def pick_input(self):
        desktop = os.path.expanduser("~/Desktop")
        p = filedialog.askopenfilename(
            title="选择 Minecraft 录屏视频",
            initialdir=desktop if os.path.isdir(desktop) else os.path.expanduser("~"),
            filetypes=[("Video files", "*.mov *.mp4 *.mkv *.m4v"), ("All files", "*.*")],
        )
        if p:
            self.in_var.set(p)
            if self.ffprobe_bin:
                r = subprocess.run(
                    [self.ffprobe_bin, "-v", "error", "-show_entries", "format=duration", "-of", "default=noprint_wrappers=1:nokey=1", p],
                    capture_output=True,
                    text=True,
                )
                if r.returncode == 0 and r.stdout.strip():
                    try:
                        dur = float(r.stdout.strip())
                        self.status_var.set(f"已选视频，总时长约 {dur:.2f} 秒。建议裁剪控制在 3.5~5 秒内。")
                    except ValueError:
                        pass

    def start_convert(self):
        if not self.ffmpeg_bin:
            messagebox.showerror("缺少 ffmpeg", "未找到 ffmpeg，请在终端执行 brew install ffmpeg")
            return
        in_path = self.in_var.get().strip()
        if not in_path or not os.path.isfile(in_path):
            messagebox.showwarning("未选择文件", "请先选择一个有效的录屏视频文件 (.mov / .mp4)")
            return

        try:
            crop_top = max(0, int(self.crop_var.get().strip() or "0"))
        except ValueError:
            crop_top = 0

        out_dir = os.path.dirname(in_path)
        stem = os.path.splitext(os.path.basename(in_path))[0]
        out_path = os.path.join(out_dir, f"{stem}_modrinth.gif")
        preset_key = self.preset_var.get()
        start_s = self.start_var.get()
        end_s = self.end_var.get()

        self.run_btn.config(state=tk.DISABLED)
        self.reveal_btn.config(state=tk.DISABLED)
        self.status_var.set("正在压制并自动校准 <5MB 体积，请稍候几秒...")

        def worker():
            ok, msg = convert_to_gif(in_path, out_path, preset_key, crop_top, start_s, end_s, self.ffmpeg_bin)
            self.root.after(0, lambda: self.on_done(ok, msg, out_path))

        threading.Thread(target=worker, daemon=True).start()

    def on_done(self, ok: bool, msg: str, out_path: str):
        self.run_btn.config(state=tk.NORMAL)
        if ok:
            self.last_output = out_path
            self.reveal_btn.config(state=tk.NORMAL)
            self.status_var.set(f"生成成功！体积与参数：{msg}\n保存位置：{out_path}")
        else:
            self.status_var.set(f"转换失败：\n{msg}")

    def reveal_output(self):
        if self.last_output and os.path.exists(self.last_output):
            subprocess.run(["open", "-R", self.last_output])


def main():
    files = [a for a in sys.argv[1:] if os.path.isfile(a)]
    GifMakerApp(files)


if __name__ == "__main__":
    main()
