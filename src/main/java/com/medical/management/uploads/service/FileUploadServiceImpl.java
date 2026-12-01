package com.medical.management.uploads.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.medical.management.common.exception.BadRequestException;
import com.medical.management.uploads.dto.FileUploadResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileUploadServiceImpl implements FileUploadService {

    private final Cloudinary cloudinary;

    @Override
    @SuppressWarnings("unchecked")
    public FileUploadResponse uploadFile(MultipartFile file, String folder) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("File upload must not be empty");
        }

        String targetFolder = (folder != null && !folder.trim().isEmpty()) ? folder.trim() : "nhakhoa";

        try {
            Map<String, Object> uploadResult = cloudinary.uploader().upload(
                    file.getBytes(),
                    ObjectUtils.asMap(
                            "folder", targetFolder,
                            "resource_type", "auto"
                    )
            );

            Object bytesObj = uploadResult.get("bytes");
            Long bytes = bytesObj instanceof Number ? ((Number) bytesObj).longValue() : null;

            return FileUploadResponse.builder()
                    .url((String) uploadResult.get("secure_url"))
                    .publicId((String) uploadResult.get("public_id"))
                    .format((String) uploadResult.get("format"))
                    .resourceType((String) uploadResult.get("resource_type"))
                    .bytes(bytes)
                    .originalFilename(file.getOriginalFilename())
                    .build();
        } catch (IOException ex) {
            log.error("Failed to upload file to Cloudinary", ex);
            throw new BadRequestException("Failed to upload file to Cloudinary: " + ex.getMessage());
        }
    }

    @Override
    public void deleteFile(String publicId) {
        if (publicId == null || publicId.trim().isEmpty()) {
            throw new BadRequestException("publicId must not be empty");
        }

        try {
            cloudinary.uploader().destroy(publicId.trim(), ObjectUtils.emptyMap());
        } catch (IOException ex) {
            log.error("Failed to delete file from Cloudinary: {}", publicId, ex);
            throw new BadRequestException("Failed to delete file from Cloudinary: " + ex.getMessage());
        }
    }
}

