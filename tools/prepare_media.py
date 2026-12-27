"""Reads and writes pictures, sounds and videos for the other prepare_*.py, with numpy and PyAV (which brings FFmpeg)."""
import struct
import wave
import zlib

import av
import numpy as np


def bytes_of(frame):
    """The picture as it is stored, with red, green, blue and alpha, and what is its brightest."""
    if frame.format.name in ("gbrpf16le", "gbrapf16le", "gbrpf32le", "gbrapf32le"):  # .exr: one plane for each colour, of any brightness
        kind = "<f2" if "f16" in frame.format.name else "<f4"
        planes = [np.frombuffer(plane, kind).reshape(frame.height, -1)[:, :frame.width].astype(np.float32) for plane in frame.planes]
        green, blue, red, *alpha = planes
        return np.dstack([red, green, blue, *(alpha or [np.ones_like(red)])]), 1
    if frame.format.name not in ("rgba", "rgb24", "gray", "ya8", "rgba64be", "rgb48be", "gray16be", "ya16be"):
        return frame.to_ndarray(format="rgba"), 255
    plane, line = frame.planes[0], frame.planes[0].line_size
    channels = {"g": 1, "y": 2}.get(frame.format.name[0], 4 if "a" in frame.format.name else 3)
    deep = frame.format.name.endswith("be")
    rows = np.frombuffer(plane, np.uint8).reshape(frame.height, line)[:, :frame.width * channels * (2 if deep else 1)]
    picture = (np.frombuffer(rows.tobytes(), ">u2") if deep else rows).reshape(frame.height, frame.width, channels)
    most = 65535 if deep else 255
    if channels < 3:
        picture = np.concatenate([np.repeat(picture[..., :1], 3, 2), picture[..., 1:]], 2)
    if picture.shape[2] == 3:
        picture = np.concatenate([picture, np.full((*picture.shape[:2], 1), most, picture.dtype)], 2)
    return picture, most


def read_picture(path):
    """Rows from the top, 0 to 1, always with alpha."""
    with av.open(str(path)) as file:
        picture, most = bytes_of(next(file.decode(video=0)))
    return picture.astype(np.float32) / np.float32(most)


def write_picture(pixels, target):
    """A .png with 8 bits for each of the four channels, of rows from the top, 0 to 1."""
    height, width = pixels.shape[:2]
    rows = (np.clip(pixels, 0, 1).astype(np.float32) * 255 + 0.5).astype(np.uint8).reshape(height, width * 4)
    above = np.vstack([np.zeros((1, width * 4), np.uint8), rows[:-1]])
    before = np.hstack([np.zeros((height, 4), np.uint8), rows[:, :-4]])
    average = ((before.astype(np.uint16) + above) // 2).astype(np.uint8)
    ways = np.stack([rows, rows - before, rows - above, rows - average])  # the filters 0 to 3 of .png
    best = np.abs(ways.view(np.int8).astype(np.int16)).sum(2).argmin(0)
    data = np.hstack([best[:, None].astype(np.uint8), ways[best, np.arange(height)]]).tobytes()

    def chunk(kind, content):
        return struct.pack(">I", len(content)) + kind + content + struct.pack(">I", zlib.crc32(kind + content))
    target.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
                       + chunk(b"IDAT", zlib.compress(data, 6)) + chunk(b"IEND", b""))


def read_frames(path):
    """All pictures of a video: red, green and blue, rows from the top, 0 to 1."""
    with av.open(str(path)) as file:
        return [frame.to_ndarray(format="rgb24").astype(np.float32) / 255 for frame in file.decode(video=0)]


def read_sound(path, rate, channels):
    """One row for each moment, -1 to 1. As one channel, two are added up."""
    with av.open(str(path)) as file:
        have = file.streams.audio[0].codec_context.layout
        resampler = av.AudioResampler(format="flt", layout=have, rate=rate)
        parts = [part.to_ndarray() for frame in [*file.decode(audio=0), None] for part in resampler.resample(frame)]
    samples = np.concatenate(parts, 1).reshape(-1, have.nb_channels)
    return samples.sum(1, keepdims=True) if channels == 1 else np.broadcast_to(samples, (len(samples), channels))


def write_sound(samples, rate, target):
    """A .wav with 16 bits."""
    with wave.open(str(target), "wb") as file:
        file.setparams((samples.shape[1], 2, rate, 0, "NONE", ""))
        file.writeframes(np.clip(np.rint(samples * 32768), -32768, 32767).astype("<i2").tobytes())
