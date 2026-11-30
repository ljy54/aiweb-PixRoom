package com.pixroom.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ModelCatalogTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void parsesOpenAiCompatibleModelList() throws Exception {
        var root = json.readTree("""
                {"object":"list","data":[
                  {"id":"glm-4.6","object":"model"},
                  {"id":"glm-4.6v","object":"model"},
                  {"id":"gpt-4o","object":"model"}
                ]}
                """);

        List<ModelCatalog.Model> models = ModelCatalog.parse(root);

        assertThat(models).extracting(ModelCatalog.Model::id)
                .containsExactly("glm-4.6", "glm-4.6v", "gpt-4o");
        assertThat(models).extracting(ModelCatalog.Model::vision)
                .containsExactly(false, true, true);
    }

    @Test
    void parsesOllamaTagsAndDedupes() throws Exception {
        var root = json.readTree("""
                {"models":[{"name":"qwen2.5:7b"},{"name":"llava:latest"},{"name":"qwen2.5:7b"}]}
                """);

        List<ModelCatalog.Model> models = ModelCatalog.parse(root);

        assertThat(models).extracting(ModelCatalog.Model::id)
                .containsExactly("qwen2.5:7b", "llava:latest");
        assertThat(models).extracting(ModelCatalog.Model::vision)
                .containsExactly(false, true);
    }

    @Test
    void trustsDeclaredImageCapability() throws Exception {
        var root = json.readTree("""
                {"data":[{"id":"my-custom-model","capabilities":["text","image"]}]}
                """);

        assertThat(ModelCatalog.parse(root)).singleElement()
                .satisfies(model -> {
                    assertThat(model.id()).isEqualTo("my-custom-model");
                    assertThat(model.vision()).isTrue();
                });
    }

    @Test
    void derivesModelsPathFromCompletionsPath() {
        assertThat(ModelCatalog.modelsPath("/v4/chat/completions")).isEqualTo("/v4/models");
        assertThat(ModelCatalog.modelsPath("/v1/chat/completions")).isEqualTo("/v1/models");
        assertThat(ModelCatalog.modelsPath("/chat/completions")).isEqualTo("/models");
        assertThat(ModelCatalog.modelsPath("/v1/chat/completions/")).isEqualTo("/v1/models");
        assertThat(ModelCatalog.modelsPath("")).isEqualTo("/models");
    }

    @Test
    void recognizesCommonVisionModelNames() {
        assertThat(ModelCatalog.looksVisionCapable("glm-4.6v")).isTrue();
        assertThat(ModelCatalog.looksVisionCapable("qwen2.5-vl-72b")).isTrue();
        assertThat(ModelCatalog.looksVisionCapable("deepseek-vl2")).isTrue();
        assertThat(ModelCatalog.looksVisionCapable("gpt-4o-mini")).isTrue();
        assertThat(ModelCatalog.looksVisionCapable("deepseek-chat")).isFalse();
        assertThat(ModelCatalog.looksVisionCapable("glm-4.6")).isFalse();
    }
}
