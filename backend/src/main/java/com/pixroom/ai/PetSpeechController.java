package com.pixroom.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.common.exception.ApiException;
import com.pixroom.common.util.RateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.Map;
import java.util.Set;

@RestController
public class PetSpeechController {
    private static final String ZHIPU = "https://open.bigmodel.cn/api";
    private static final int MAX_AUDIO_BYTES = 2 * 1024 * 1024;
    private static final MediaType WAV = MediaType.parseMediaType("audio/wav");
    private static final Set<String> VOICES = Set.of("tongtong", "xiaochen", "chuichui");
    private static final Map<String, Double> VOLUMES = Map.of("soft", .9, "normal", 1.0, "bright", 1.05);

    public record Speech(String text, String voice, double rate, String voiceStyle, String provider) {}

    private final RestClient http;
    private final RateLimiter limiter;
    private final boolean enabled;
    private final String speechKey;
    private final ObjectMapper json;
    private final MeloSpeech melo;

    public PetSpeechController(RateLimiter limiter, ObjectMapper json, MeloSpeech melo,
                               @Value("${ai.tts.enabled:false}") boolean enabled,
                               @Value("${ai.tts.api-key:}") String speechKey) {
        this.limiter = limiter;
        this.enabled = enabled;
        this.speechKey = speechKey.strip();
        this.json = json;
        this.melo = melo;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(7));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @PostMapping("/api/ai/speech")
    public ResponseEntity<byte[]> speak(@RequestAttribute("userId") long userId, @RequestBody Speech request) {
        String text = request.text == null ? "" : request.text.strip();
        boolean local = "melo".equals(request.provider);
        boolean glm = request.provider == null || "glm".equals(request.provider);
        if (text.isEmpty() || text.codePointCount(0, text.length()) > 80
                || !(local || glm) || (glm && (request.voice == null || !VOICES.contains(request.voice)))
                || request.voiceStyle == null || !VOLUMES.containsKey(request.voiceStyle)
                || !(request.rate >= .85 && request.rate <= 1.15)) {
            throw ApiException.badRequest("语音参数不合法，单次最多朗读 80 字");
        }
        if (!local && !enabled) throw unavailable();
        limiter.check("speech-minute:" + userId, 12, Duration.ofMinutes(1));
        byte[] audio = local
                ? melo.synthesize(text, request.rate, VOLUMES.get(request.voiceStyle), MAX_AUDIO_BYTES)
                : synthesizeGlm(userId, text, request);
        if (audio == null || audio.length <= 44 || audio.length > MAX_AUDIO_BYTES
                || !tag(audio, 0, "RIFF") || !tag(audio, 8, "WAVE")) throw unavailable();
        return ResponseEntity.ok().contentType(WAV).cacheControl(CacheControl.noStore()).body(audio);
    }

    private byte[] synthesizeGlm(long userId, String text, Speech request) {
        // 只允许显式配置的 ai.tts.api-key；绝不回落到服务器 ai.api-key。
        if (speechKey.isEmpty()) throw unavailable();
        limiter.check("speech-day:" + userId, 80, Duration.ofDays(1));
        try {
            return http.post().uri(ZHIPU + "/paas/v4/audio/speech")
                    .headers(headers -> headers.setBearerAuth(speechKey))
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(WAV)
                    .body(Map.of("model", "glm-tts", "input", text, "voice", request.voice,
                            "speed", request.rate, "volume", VOLUMES.get(request.voiceStyle), "response_format", "wav"))
                    .exchange((sent, response) -> {
                        if (response.getStatusCode().value() == 429) {
                            var problem = json.readTree(response.getBody().readNBytes(4096));
                            if (problem != null && "1113".equals(problem.path("error").path("code").asText())) {
                                throw new ApiException(42402, 424, "智谱语音额度不可用");
                            }
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) throw unavailable();
                        return response.getBody().readNBytes(MAX_AUDIO_BYTES + 1);
                    });
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private static boolean tag(byte[] data, int offset, String value) {
        for (int i = 0; i < value.length(); i++) {
            if (data[offset + i] != value.charAt(i)) return false;
        }
        return true;
    }

    private static ApiException unavailable() {
        return new ApiException(42401, 424, "服务端朗读暂不可用");
    }
}
