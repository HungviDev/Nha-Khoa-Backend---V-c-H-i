package com.medical.management.uploads.controller;

import com.medical.management.common.response.ApiResponse;
import com.medical.management.uploads.dto.FileUploadResponse;
import com.medical.management.uploads.service.FileUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
@Tag(name = "Files", description = "File upload and deletion APIs via Cloudinary")
public class FileUploadController {

    private final FileUploadService fileUploadService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a file (image, pdf, etc.) to Cloudinary")
    public ResponseEntity<ApiResponse<FileUploadResponse>> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "folder", defaultValue = "nhakhoa") String folder) {

        FileUploadResponse response = fileUploadService.uploadFile(file, folder);
        return ResponseEntity.ok(ApiResponse.success("File uploaded successfully", response));
    }

    @DeleteMapping
    @Operation(summary = "Delete a file from Cloudinary by publicId")
    public ResponseEntity<ApiResponse<Void>> deleteFile(@RequestParam("publicId") String publicId) {
        fileUploadService.deleteFile(publicId);
        return ResponseEntity.ok(ApiResponse.success("File deleted successfully", null));
    }
}

