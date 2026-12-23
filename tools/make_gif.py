#!/usr/bin/env python3
"""
Kinetic Ragdoll - Modrinth High-Quality / Small-Size GIF Maker
Uses two-pass ffmpeg palettegen (stats_mode=diff) + bayer dithering optimized for Minecraft recordings.
"""
import os
import shutil
import subprocess
import sys
import tempfile
import threading
import tkinter as tk
from tkinter import filedialog, messagebox, ttk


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
    "极清丝滑 (1280×720 · 50fps · 复刻 Ragdoll Deaths)": (1280, 50, 2),
    "标准高清 (1280×720 · 30fps · 推荐体积最小)": (1280, 30, 2),
    "紧凑轻量 (960×540 · 24fps · 适合 6~10 秒长片段)": (960, 24, 3),
}


def convert_to_gif(
    input_path: str,
    output_path: str,
    width: int,
    fps: int,
    bayer_scale: int,
    start_sec: str,
    end_sec: str,
    ffmpeg_bin: str,
) -> tuple[bool, str]:
    trim_args = []
    if start_sec.strip():
        trim_args += ["-ss", start_sec.strip()]
    if end_sec.strip():
        trim_args += ["-to", end_sec.strip()]

    with tempfile.TemporaryDirectory() as tmpdir:
        palette_path = os.path.join(tmpdir, "palette.png")
        vf_base = f"fps={fps},scale={width}:-2:flags=lanczos"
        vf_pal = f"{vf_base},palettegen=max_colors=256:stats_mode=diff"
        vf_use = f"{vf_base}[x];[x][1:v]paletteuse=dither=bayer:bayer_scale={bayer_scale}:diff_mode=rectangle"

        cmd1 = [ffmpeg_bin, "-y", *trim_args, "-i", input_path, "-vf", vf_pal, palette_path]
        r1 = subprocess.run(cmd1, capture_output=True, text=True)
        if r1.returncode != 0:
            return False, r1.stderr[-1200:]

        cmd2 = [
            ffmpeg_bin,
            "-y",
            *trim_args,
            "-i",
            input_path,
            "-i",
            palette_path,
            "-lavfi",
            vf_use,
            output_path,
        ]
        r2 = subprocess.run(cmd2, capture_output=True, text=True)
        if r2.returncode != 0:
            return False, r2.stderr[-1200:]

    size_kb = os.path.getsize(output_path) / 1024.0
    if size_kb >= 1024.0:
        size_str = f"{size_kb / 1024.0:.2f} MB"
    else:
        size_str = f"{size_kb:.1f} KB"
    return True, size_str


class GifMakerApp:
    def __init__(self, initial_files: list[str]):
        self.root = tk.Tk()
        self.root.title("Modrinth 高清小体积 GIF 制作器")
        self.root.geometry("620x420")
        self.root.resizable(False, False)

        self.ffmpeg_bin = find_ffmpeg()
        self.ffprobe_bin = find_ffprobe()
        self.last_output = ""

        pad = {"padx": 14, "pady": 6}
        frm = ttk.Frame(self.root, padding=14)
        frm.pack(fill=tk.BOTH, expand=True)

        ttk.Label(frm, text="Modrinth 高清低体积动图工具（Minecraft 像素调色板优化）", font=("PingFang SC", 14, "bold")).grid(
            row=0, column=0, columnspan=3, sticky="w", pady=(0, 8)
        )

        ttk.Label(frm, text="输入视频 (.mov / .mp4):").grid(row=1, column=0, sticky="w", **pad)
        self.in_var = tk.StringVar(value=initial_files[0] if initial_files else "")
        ttk.Entry(frm, textvariable=self.in_var, width=42).grid(row=1, column=1, sticky="ew", padx=4)
        ttk.Button(frm, text="选择文件...", command=self.pick_input).grid(row=1, column=2, padx=(4, 0))

        ttk.Label(frm, text="画质与帧率档位:").grid(row=2, column=0, sticky="w", **pad)
        self.preset_var = tk.StringVar(value=list(PRESETS.keys())[0])
        ttk.Combobox(frm, textvariable=self.preset_var, values=list(PRESETS.keys()), state="readonly", width=40).grid(
            row=2, column=1, columnspan=2, sticky="ew", padx=4
        )

        ttk.Label(frm, text="截取开始时间 (秒, 可空):").grid(row=3, column=0, sticky="w", **pad)
        self.start_var = tk.StringVar(value="")
        ttk.Entry(frm, textvariable=self.start_var, width=16).grid(row=3, column=1, sticky="w", padx=4)

        ttk.Label(frm, text="截取结束时间 (秒, 可空):").grid(row=4, column=0, sticky="w", **pad)
        self.end_var = tk.StringVar(value="")
        ttk.Entry(frm, textvariable=self.end_var, width=16).grid(row=4, column=1, sticky="w", padx=4)

        ttk.Label(
            frm,
            text="小贴士：用 Cmd+Shift+5 录屏后一般开头有 1~2 秒切回游戏，可填 开始=1.5 结束=6.0 只保留精华 4.5 秒！",
            foreground="#666666",
            wraplength=560,
        ).grid(row=5, column=0, columnspan=3, sticky="w", padx=14, pady=(2, 10))

        btn_row = ttk.Frame(frm)
        btn_row.grid(row=6, column=0, columnspan=3, pady=10)
        self.run_btn = ttk.Button(btn_row, text="开始生成高清 GIF", command=self.start_convert)
        self.run_btn.pack(side=tk.LEFT, padx=8)
        self.reveal_btn = ttk.Button(btn_row, text="在访达中显示 GIF", command=self.reveal_output, state=tk.DISABLED)
        self.reveal_btn.pack(side=tk.LEFT, padx=8)

        self.status_var = tk.StringVar(
            value="ffmpeg 就绪" if self.ffmpeg_bin else "未检测到 ffmpeg，请先运行 brew install ffmpeg"
        )
        ttk.Label(frm, textvariable=self.status_var, foreground="#0a7", wraplength=560).grid(
            row=7, column=0, columnspan=3, sticky="w", padx=14, pady=8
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
                        self.status_var.set(f"已选视频，总时长约 {dur:.2f} 秒。建议裁剪控制在 4~6 秒内。")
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

        out_dir = os.path.dirname(in_path)
        stem = os.path.splitext(os.path.basename(in_path))[0]
        out_path = os.path.join(out_dir, f"{stem}_modrinth.gif")
        width, fps, bayer = PRESETS[self.preset_var.get()]
        start_s = self.start_var.get()
        end_s = self.end_var.get()

        self.run_btn.config(state=tk.DISABLED)
        self.reveal_btn.config(state=tk.DISABLED)
        self.status_var.set("正在进行两遍调色板高清压制，请稍候 2~5 秒...")

        def worker():
            ok, msg = convert_to_gif(in_path, out_path, width, fps, bayer, start_s, end_s, self.ffmpeg_bin)
            self.root.after(0, lambda: self.on_done(ok, msg, out_path))

        threading.Thread(target=worker, daemon=True).start()

    def on_done(self, ok: bool, msg: str, out_path: str):
        self.run_btn.config(state=tk.NORMAL)
        if ok:
            self.last_output = out_path
            self.reveal_btn.config(state=tk.NORMAL)
            self.status_var.set(f"生成成功！文件大小：{msg}\n保存位置：{out_path}")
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
