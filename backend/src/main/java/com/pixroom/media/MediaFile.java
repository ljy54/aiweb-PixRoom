package com.pixroom.media;

import org.springframework.core.io.Resource;

public record MediaFile(Resource resource, String mime, String filename) {
}
