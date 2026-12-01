package com.medical.management.uploads.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileUploadResponse {

    private String url;
    private String publicId;
    private String format;
    private String resourceType;
    private Long bytes;
    private String originalFilename;
}

