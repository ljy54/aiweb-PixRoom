"""Offline MeloTTS worker. Reads UTF-8 JSON lines and returns length-prefixed WAVs."""

import array
import io
import json
import math
from pathlib import Path
import struct
import sys
import wave

import sherpa_onnx

TARGET_RMS = 10 ** (-18 / 20)
PEAK_LIMIT = 10 ** (-1 / 20)
MAX_GAIN = 8.0


def load_model(model_dir):
    vits = sherpa_onnx.OfflineTtsVitsModelConfig(
        model=str(model_dir / "model.onnx"),
        lexicon=str(model_dir / "lexicon.txt"),
        tokens=str(model_dir / "tokens.txt"),
    )
    config = sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(vits=vits, num_threads=2, provider="cpu"),
        rule_fsts=",".join(str(model_dir / rule) for rule in ("phone.fst", "date.fst", "number.fst")),
        max_num_sentences=1,
    )
    if not config.validate():
        raise ValueError("Invalid MeloTTS model configuration")
    return sherpa_onnx.OfflineTts(config)


def synthesize(tts, request):
    audio = tts.generate(request["text"], sid=0, speed=request["rate"])
    samples = audio.samples
    if not samples or audio.sample_rate <= 0:
        raise ValueError("MeloTTS produced no audio")
    peak = max(map(abs, samples))
    rms = math.sqrt(sum(sample * sample for sample in samples) / len(samples))
    if not math.isfinite(rms) or rms == 0:
        raise ValueError("MeloTTS produced invalid audio")
    gain = min(MAX_GAIN, TARGET_RMS / rms) * request["volume"]
    gain = min(gain, PEAK_LIMIT / peak) * 32767
    pcm = array.array("h", (round(sample * gain) for sample in samples))
    if sys.byteorder != "little":
        pcm.byteswap()
    output = io.BytesIO()
    with wave.open(output, "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(audio.sample_rate)
        wav.writeframes(pcm.tobytes())
    return output.getvalue()


def main():
    tts = load_model(Path(sys.argv[1]))
    for line in sys.stdin.buffer:
        try:
            result = synthesize(tts, json.loads(line.decode("utf-8")))
        except (ValueError, RuntimeError):
            result = b""
        sys.stdout.buffer.write(struct.pack(">I", len(result)))
        sys.stdout.buffer.write(result)
        sys.stdout.buffer.flush()


if __name__ == "__main__":
    main()
