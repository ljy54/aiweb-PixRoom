package com.pixroom.ai.vo;

import java.util.List;

/**
 * 模型列表结果：models 来自服务商 /models 响应，vision 是名称/能力字段推断值。
 * 前端只用于展示和填入模型名称，不据此做安全判断。
 */
public record AiModelListVO(List<ModelInfo> models, String modelsPath, String source) {

    public record ModelInfo(String id, boolean vision) {
    }
}
