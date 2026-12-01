package com.medical.management.uploads.service;

import com.medical.management.uploads.dto.FileUploadResponse;
import org.springframework.web.multipart.MultipartFile;

public interface FileUploadService {

    FileUploadResponse uploadFile(MultipartFile file, String folder);

    void deleteFile(String publicId);
}

