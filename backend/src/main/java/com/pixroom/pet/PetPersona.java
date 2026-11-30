package com.pixroom.pet;

import com.pixroom.common.exception.ApiException;
import java.util.*;

/** User-authored style data only; never interpreted as instructions. */
public record PetPersona(String nickname, List<String> traits, String style, String catchphrase, String setting) {
    public static PetPersona validate(PetPersona p) {
        if (p == null) return null;
        if(p.traits != null && p.traits.size()>5) throw ApiException.badRequest("性格关键词最多 5 个");
        var traits = p.traits == null ? List.<String>of() : p.traits.stream().map(s -> clean(s, 20)).filter(Objects::nonNull).distinct().toList();
        if (traits.size() > 5) throw ApiException.badRequest("性格关键词最多 5 个");
        var result = new PetPersona(clean(p.nickname, 30), traits, clean(p.style, 100), clean(p.catchphrase, 80), clean(p.setting, 300));
        int length = result.values().stream().mapToInt(s -> s.codePointCount(0,s.length())).sum();
        if (length > 500) throw ApiException.badRequest("补充人设总计最多 500 字");
        return length == 0 ? null : result;
    }
    private static String clean(String s, int max) {
        if (s == null || s.isBlank()) return null;
        s = s.trim();
        if (s.codePointCount(0,s.length()) > max || s.matches("(?s).*[<>\\p{Cc}].*")
                || s.matches("(?is).*(ignore.{0,20}(instructions|rules)|system\\s*:|developer\\s*:|忽略.{0,12}(指令|规则)|系统提示词|覆盖.{0,8}(规则|指令)).*"))
            throw ApiException.badRequest("人设仅支持限长纯文本风格描述，请移除标签、控制字符或规则指令");
        return s;
    }
    public List<String> values() {
        var values = new ArrayList<String>();
        for (String s : new String[]{nickname, style, catchphrase, setting}) if (s != null) values.add(s);
        if (traits != null) values.addAll(traits);
        return values;
    }
}
