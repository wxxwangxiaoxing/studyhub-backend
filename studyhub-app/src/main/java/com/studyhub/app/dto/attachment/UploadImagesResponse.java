package com.studyhub.app.dto.attachment;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class UploadImagesResponse {

    private List<String> urls;
}
