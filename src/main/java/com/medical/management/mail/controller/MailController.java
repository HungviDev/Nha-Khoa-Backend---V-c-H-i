package com.medical.management.mail.controller;

import com.medical.management.common.response.ApiResponse;
import com.medical.management.mail.dto.SendMailRequest;
import com.medical.management.mail.service.EmailService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/mail")
@RequiredArgsConstructor
@Tag(name = "Mail", description = "Email notification APIs via Gmail SMTP")
public class MailController {

    private final EmailService emailService;

    @PostMapping("/send")
    @PreAuthorize("hasAnyRole('ADMIN', 'DOCTOR')")
    @Operation(summary = "Send a custom email via Gmail SMTP (ADMIN/DOCTOR)")
    public ResponseEntity<ApiResponse<Void>> sendMail(@Valid @RequestBody SendMailRequest request) {
        emailService.sendEmail(request.getToEmail(), request.getSubject(), request.getBody());
        return ResponseEntity.ok(ApiResponse.success("Gửi email thành công tới " + request.getToEmail(), null));
    }

    @PostMapping("/appointment/{appointmentId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DOCTOR')")
    @Operation(summary = "Send appointment notification email to the patient's email in DB")
    public ResponseEntity<ApiResponse<Void>> sendAppointmentMail(@PathVariable Long appointmentId) {
        emailService.sendAppointmentNotificationById(appointmentId);
        return ResponseEntity.ok(ApiResponse.success("Đã gửi email thông báo lịch hẹn #" + appointmentId, null));
    }
}

