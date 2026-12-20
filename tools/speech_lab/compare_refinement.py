"""Chinese paired replay using production Kotlin VAD gain, segmentation and transcript assembly.

Synchronous native inference evaluates text quality only; it does not emulate Android
queues, microphone capture, wall-clock deadlines or device memory. No product edits.
"""
import argparse, base64, hashlib, importlib.util, json, os, subprocess, time
from pathlib import Path
import numpy as np
import sherpa_onnx as so
import soundfile as sf

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent

def _file_sha256(path: Path):
    if not path or not path.is_file():
        return None
    return hashlib.file_digest(path.open('rb'), 'sha256').hexdigest()


def _load_xasr(model_dir: Path, threads: int, hotwords: Path | None, beam_size: int, hotwords_score: float):
    kwargs = dict(
        encoder=str(model_dir / 'encoder-epoch-99-avg-1.int8.onnx'),
        decoder=str(model_dir / 'decoder-epoch-99-avg-1.onnx'),
        joiner=str(model_dir / 'joiner-epoch-99-avg-1.int8.onnx'),
        tokens=str(model_dir / 'tokens.txt'),
        num_threads=threads,
    )
    if hotwords is not None:
        kwargs.update(
            modeling_unit='cjkchar',
            decoding_method='modified_beam_search',
            max_active_paths=beam_size,
            hotwords_file=str(hotwords),
            hotwords_score=hotwords_score,
        )
    return so.OfflineRecognizer.from_transducer(**kwargs)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--manifest', type=Path, required=True)
    p.add_argument('--output', type=Path, required=True)
    p.add_argument('--java', type=Path, required=True)
    p.add_argument('--language', choices=['zh'], default='zh')
    p.add_argument('--mode', choices=['paraformer-sensevoice', 'paraformer-xasr', 'xasr'], default=None)
    p.add_argument('--models-root', type=Path, default=Path(os.environ['CYIME_MODELS_ROOT']) if os.environ.get('CYIME_MODELS_ROOT') else None)
    p.add_argument('--paraformer-dir', type=Path, default=None)
    p.add_argument('--sensevoice-dir', type=Path, default=None)
    p.add_argument('--xasr-dir', type=Path, default=Path(os.environ['CYIME_REPLAY_FINALIZER']) if os.environ.get('CYIME_REPLAY_FINALIZER') else None)
    p.add_argument('--vad', type=Path, default=ROOT / 'app/build/generated/speech-assets/speech/silero_vad.onnx')
    p.add_argument('--offline-threads', type=int, default=2)
    p.add_argument('--hotwords', type=Path, default=None)
    p.add_argument('--beam-size', type=int, default=4)
    p.add_argument('--hotwords-score', type=float, default=1.5)
    a = p.parse_args()
    if a.mode is None:
        a.mode = 'paraformer-xasr' if a.xasr_dir is not None else 'paraformer-sensevoice'
    a.output.mkdir(parents=True, exist_ok=False)
    out = a.output.resolve()
    rows = {r['id']: r for r in json.loads(a.manifest.read_text(encoding='utf8'))['clips'] if r['language'] == a.language}
    gain = float(os.environ.get('CYIME_REPLAY_GAIN', '1'))
    for name, row in rows.items():
        pcm, sr = sf.read(row['path'], dtype='float32')
        assert sr == 16000 and pcm.ndim == 1
        # Optional fixed attenuation reproduces a quiet microphone with the same clips.
        (pcm * gain).astype('<f4').tofile(out / (name + '.raw.f32'))
    spec = importlib.util.spec_from_file_location('glide', ROOT / 'tools/glide_lab/run.py')
    helper = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(helper)
    cache = Path(os.environ.get('GRADLE_USER_HOME', str(Path.home() / '.gradle'))) / 'caches/modules-2/files-2.1'
    _, jars, stdlib = helper.compiler_paths(cache)
    sources = [ROOT / 'app/src/main/java/com/kingzcheung/xime/speech' / f for f in ['SpeechDetectionLevel.kt', 'SpeechSegmentation.kt']] + [HERE / 'RefinementReplay.kt']
    jar = out / 'refinement-replay.jar'
    helper.execute([a.java, '-Xmx512m', '-Dfile.encoding=UTF-8', '-cp', os.pathsep.join(map(str, jars)),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
        '-classpath', os.pathsep.join(map(str, [stdlib, jars[-1]])), '-d', jar, *sources], out / 'compile.log')

    def resolve_dir(explicit: Path | None, *subnames: str) -> Path:
        if explicit is not None:
            return explicit
        if a.models_root is not None:
            for sub in subnames:
                cand = a.models_root / sub
                if cand.is_dir():
                    return cand
        raise FileNotFoundError(f"Missing model directory; pass explicit flag or --models-root for {subnames}")

    vad = a.vad
    uses_xasr = a.mode in ('paraformer-xasr', 'xasr')
    first = None
    preview_model = 'none'
    model_files: list[Path] = []
    if a.mode != 'xasr':
        para = resolve_dir(a.paraformer_dir, 'paraformer-zh-en-int8', 'sherpa-onnx-streaming-paraformer-bilingual-zh-en')
        first = so.OnlineRecognizer.from_paraformer(
            encoder=str(para / 'encoder.int8.onnx'),
            decoder=str(para / 'decoder.int8.onnx'),
            tokens=str(para / 'tokens.txt'),
            num_threads=1,
            enable_endpoint_detection=False,
        )
        preview_model = 'paraformer-zh-en-int8'
        model_files += [para / 'encoder.int8.onnx', para / 'decoder.int8.onnx', para / 'tokens.txt']

    if uses_xasr:
        xdir = resolve_dir(a.xasr_dir, 'xasr-zh-en-punct-int8', 'sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03')
        second = _load_xasr(xdir, a.offline_threads, a.hotwords, a.beam_size, a.hotwords_score)
        final_model = 'xasr-zh-en-punct-int8'
        fit = lambda arr: np.pad(arr, (0, max(0, 4000 - len(arr))))
        model_files += [xdir / 'encoder-epoch-99-avg-1.int8.onnx', xdir / 'decoder-epoch-99-avg-1.onnx', xdir / 'joiner-epoch-99-avg-1.int8.onnx', xdir / 'tokens.txt']
    else:
        sense = resolve_dir(a.sensevoice_dir, 'sensevoice-multilingual-int8', 'sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17')
        second = so.OfflineRecognizer.from_sense_voice(
            model=str(sense / 'model.int8.onnx'),
            tokens=str(sense / 'tokens.txt'),
            language='zh',
            use_itn=True,
            num_threads=a.offline_threads,
        )
        final_model = 'sensevoice-multilingual-int8'
        fit = lambda arr: arr
        model_files += [sense / 'model.int8.onnx', sense / 'tokens.txt']

    config = so.VadModelConfig()
    config.sample_rate = 16000
    config.num_threads = 1
    v = config.silero_vad
    v.model = str(vad)
    v.threshold = .6
    v.min_silence_duration = .064
    v.min_speech_duration = .15
    v.window_size = 512
    v.max_speech_duration = 30
    results = []
    env = os.environ.copy()
    if a.mode == 'xasr' and not env.get('CYIME_REPLAY_MODES'):
        env['CYIME_REPLAY_MODES'] = 'xasr'
    command = [str(a.java), '-Dfile.encoding=UTF-8', '-cp', os.pathsep.join(map(str, [jar, stdlib])),
        'com.kingzcheung.xime.speech.RefinementReplayKt', str(out), a.language]

    def unpack(s):
        return np.frombuffer(base64.b64decode(s), dtype='<f4').copy()

    def pack(s):
        return base64.b64encode(s.encode('utf8')).decode('ascii')

    with (out / 'bridge.log').open('w', encoding='utf8') as errors:
        bridge = subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=errors, text=True, encoding='utf8', bufsize=1, env=env)
        try:
            for line in bridge.stdout:
                parts = line.rstrip('\n').split('\t')
                op = parts[0]
                reply = ''
                if op == 'CASE':
                    name, mode = parts[1:]
                    detector = so.VoiceActivityDetector(config, buffer_size_in_seconds=60)
                    stream = None
                    regions = []
                    started = time.perf_counter()
                elif op == 'VAD':
                    detector.accept_waveform(unpack(parts[1]))
                    reply = str(int(detector.is_speech_detected()))
                    while not detector.empty():
                        detector.pop()
                elif op == 'REREAD':
                    s = second.create_stream()
                    s.accept_waveform(16000, fit(unpack(parts[1])))
                    second.decode_stream(s)
                    reply = pack('' if 'nospeech' in s.result.lang.lower() else s.result.text)
                    del s
                elif op == 'RESET':
                    detector.reset()
                elif op == 'AUDIO':
                    if stream is None:
                        stream = first.create_stream()
                    stream.accept_waveform(16000, unpack(parts[1]))
                    while first.is_ready(stream):
                        first.decode_stream(stream)
                    reply = pack(first.get_result(stream))
                elif op == 'END':
                    if first is not None and stream is not None:
                        stream.set_option('is_final', '1')
                        stream.input_finished()
                        while first.is_ready(stream):
                            first.decode_stream(stream)
                        initial = first.get_result(stream)
                        stream = None
                    else:
                        initial = ''
                    audio = unpack(parts[2])
                    refined = ''
                    if mode.startswith('refinement') or mode == 'xasr':
                        s = second.create_stream()
                        s.accept_waveform(16000, fit(audio))
                        second.decode_stream(s)
                        refined = '' if 'nospeech' in s.result.lang.lower() else s.result.text
                        del s
                    regions.append(dict(boundary=parts[1], duration_s=len(audio) / 16000, first=initial, second=refined))
                    reply = pack(initial) + '|' + pack(refined)
                elif op == 'DONE':
                    result = dict(**rows[name], mode=mode, first=base64.b64decode(parts[1]).decode('utf8'),
                        second=base64.b64decode(parts[2]).decode('utf8'), regions=regions, decode_s=time.perf_counter() - started)
                    results.append(result)
                    print(name, mode, len(regions), flush=True)
                    (out / 'progress.json').write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding='utf8')
                else:
                    raise RuntimeError(line)
                bridge.stdin.write(reply + '\n')
                bridge.stdin.flush()
            if bridge.wait() != 0:
                raise RuntimeError((out / 'bridge.log').read_text(encoding='utf8'))
        finally:
            if bridge.poll() is None:
                bridge.kill()
    report = dict(
        complete=True,
        runtime=so.__version__,
        language=a.language,
        mode=a.mode,
        preview_model=preview_model,
        final_model=final_model,
        sense_language='zh' if final_model == 'sensevoice-multilingual-int8' else None,
        offline_threads=a.offline_threads,
        hotwords_file=str(a.hotwords) if a.hotwords else None,
        beam_size=a.beam_size if a.hotwords else None,
        hotwords_score=a.hotwords_score if a.hotwords else None,
        gain=gain,
        scope=__doc__,
        clips=results,
        sha256={str(f): _file_sha256(f) for f in [*sources, vad, a.manifest, *model_files]},
    )
    (out / 'results.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf8')


if __name__ == '__main__':
    main()
