package com.pixroom.ai;

import com.pixroom.ai.dto.AiChatRequest;
import com.pixroom.ai.dto.AiModelListRequest;
import com.pixroom.ai.dto.UserAiSettingRequest;
import com.pixroom.ai.vo.AiConversationDetailVO;
import com.pixroom.ai.vo.AiConversationVO;
import com.pixroom.ai.vo.AiModelListVO;
import com.pixroom.ai.vo.AiStatusVO;
import com.pixroom.ai.vo.AiTestVO;
import com.pixroom.ai.vo.UserAiSettingVO;
import com.pixroom.common.api.Result;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final PetChatService petChatService;
    private final UserAiSettingService userAiSettingService;

    public AiController(PetChatService petChatService, UserAiSettingService userAiSettingService) {
        this.petChatService = petChatService;
        this.userAiSettingService = userAiSettingService;
    }

    @GetMapping("/setting")
    public Result<UserAiSettingVO> setting(@RequestAttribute("userId") Long userId) {
        return Result.ok(userAiSettingService.getVO(userId));
    }

    @PutMapping("/setting")
    public Result<UserAiSettingVO> saveSetting(@RequestAttribute("userId") Long userId,
                                               @Valid @RequestBody UserAiSettingRequest request) {
        return Result.ok(userAiSettingService.save(userId, request));
    }

    @DeleteMapping("/setting")
    public Result<Void> clearSetting(@RequestAttribute("userId") Long userId) {
        userAiSettingService.clear(userId);
        return Result.ok();
    }

    @PostMapping("/test")
    public Result<AiTestVO> test(@RequestAttribute("userId") Long userId) {
        return Result.ok(userAiSettingService.test(userId));
    }

    /** 识别当前 Key 可用的模型列表（不会保存任何配置）。 */
    @PostMapping("/models")
    public Result<AiModelListVO> models(@RequestAttribute("userId") Long userId,
                                        @RequestBody(required = false) @Valid AiModelListRequest request) {
        return Result.ok(userAiSettingService.listModels(userId,
                request == null ? new AiModelListRequest(null, null, null, null, null) : request));
    }

    @GetMapping("/status")
    public Result<AiStatusVO> status(@RequestAttribute("userId") Long userId) {
        return Result.ok(petChatService.status(userId));
    }

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestAttribute("userId") Long userId,
                           @Valid @RequestBody AiChatRequest request) {
        return petChatService.chat(userId, request);
    }

    @GetMapping("/conversations")
    public Result<List<AiConversationVO>> conversations(@RequestAttribute("userId") Long userId,
                                                        @RequestParam(defaultValue = "20") int limit) {
        return Result.ok(petChatService.conversations(userId, limit));
    }

    @GetMapping("/conversations/{id}")
    public Result<AiConversationDetailVO> conversation(@RequestAttribute("userId") Long userId,
                                                       @PathVariable("id") Long id) {
        return Result.ok(petChatService.conversation(userId, id));
    }
}