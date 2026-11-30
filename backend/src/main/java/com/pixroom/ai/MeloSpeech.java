package com.pixroom.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.common.exception.ApiException;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class MeloSpeech {
    private static final Logger log = LoggerFactory.getLogger(MeloSpeech.class);

    private record Worker(Process process, DataInputStream stdout) {}

    private final ObjectMapper json;
    private final Path home;
    private final Path model;
    private final String python;
    private final String runner;
    private final Semaphore slot = new Semaphore(1);
    private final ExecutorService io = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "melo-tts");
        thread.setDaemon(true);
        return thread;
    });
    private Worker worker;

    public MeloSpeech(ObjectMapper json, @Value("${ai.tts.melo.dir}") String home,
                      @Value("${ai.tts.melo.python}") String python) throws IOException {
        this.json = json;
        this.home = Path.of(home).toAbsolutePath().normalize();
        this.model = this.home.resolve("vits-melo-tts-zh_en");
        this.python = python;
        // Keep multiline Python source and quotes out of Windows command-line parsing.
        byte[] script = new ClassPathResource("ai/melo_tts.py").getContentAsByteArray();
        this.runner = "exec(__import__('base64').b64decode('" + Base64.getEncoder().encodeToString(script) + "'))";
    }

    @EventListener(ApplicationReadyEvent.class)
    public void warm() {
        if (!installed()) return;
        try {
            startWorker();
        } catch (IOException e) {
            log.warn("Could not start MeloTTS: {}", e.getClass().getSimpleName());
        }
    }

    byte[] synthesize(String text, double rate, double volume, int maxBytes) {
        if (!installed()) throw new ApiException(42403, 424, "本机还没有安装 MeloTTS 模型");
        if (!slot.tryAcquire()) throw new ApiException(42403, 424, "本机语音正在合成，请稍后再试");
        try {
            Worker active = startWorker();
            var task = io.submit(() -> speak(active, text, rate, volume, maxBytes));
            try {
                return task.get(6, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                stopWorker();
                task.cancel(true);
                Thread.currentThread().interrupt();
                throw unavailable();
            } catch (TimeoutException | ExecutionException e) {
                stopWorker();
                task.cancel(true);
                log.warn("MeloTTS synthesis failed: {}", e.getClass().getSimpleName());
                throw unavailable();
            }
        } catch (IOException e) {
            log.warn("Could not start MeloTTS: {}", e.getClass().getSimpleName());
            throw unavailable();
        } finally {
            slot.release();
        }
    }

    private byte[] speak(Worker active, String text, double rate, double volume, int maxBytes) throws IOException {
        var stdin = active.process().getOutputStream();
        stdin.write(json.writeValueAsBytes(Map.of("text", text, "rate", rate, "volume", volume)));
        stdin.write('\n');
        stdin.flush();
        int bytes = active.stdout().readInt();
        if (bytes <= 44 || bytes > maxBytes) throw new IOException("Invalid MeloTTS WAV size");
        byte[] audio = active.stdout().readNBytes(bytes);
        if (audio.length != bytes) throw new EOFException("Truncated MeloTTS WAV");
        return audio;
    }

    private boolean installed() {
        return Files.isRegularFile(model.resolve("model.onnx"));
    }

    private synchronized Worker startWorker() throws IOException {
        if (worker != null && worker.process().isAlive()) return worker;
        var builder = new ProcessBuilder(python, "-X", "utf8", "-c", runner, model.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().put("PYTHONPATH", home.resolve("site").toString());
        Process process = builder.start();
        worker = new Worker(process, new DataInputStream(new BufferedInputStream(process.getInputStream())));
        return worker;
    }

    private synchronized void stopWorker() {
        if (worker == null) return;
        worker.process().destroyForcibly();
        worker = null;
    }

    @PreDestroy
    public void close() {
        stopWorker();
        io.shutdownNow();
    }

    private static ApiException unavailable() {
        return new ApiException(42403, 424, "本机 MeloTTS 暂不可用");
    }
}
