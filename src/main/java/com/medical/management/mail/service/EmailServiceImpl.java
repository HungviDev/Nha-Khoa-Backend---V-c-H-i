package com.medical.management.mail.service;

import com.medical.management.appointments.entity.Appointment;
import com.medical.management.appointments.entity.AppointmentStatus;
import com.medical.management.appointments.repository.AppointmentRepository;
import com.medical.management.common.exception.BadRequestException;
import com.medical.management.common.exception.ResourceNotFoundException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailServiceImpl implements EmailService {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final JavaMailSender mailSender;
    private final AppointmentRepository appointmentRepository;

    @Value("${spring.mail.username}")
    private String fromEmail;

    @Override
    public void sendEmail(String to, String subject, String htmlContent) {
        if (to == null || to.isBlank()) {
            throw new BadRequestException("Email người nhận không tồn tại");
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail);
            helper.setTo(to.trim());
            helper.setSubject(subject);
            helper.setText(htmlContent, true);
            mailSender.send(message);
            log.info("Email sent successfully to {} with subject '{}'", to, subject);
        } catch (MessagingException | MailException ex) {
            log.error("Failed to send email to {}: {}", to, ex.getMessage(), ex);
            throw new BadRequestException("Không thể gửi email: " + ex.getMessage());
        }
    }

    @Async
    @Override
    public void sendAppointmentCreatedEmail(Appointment appointment) {
        if (appointment == null || appointment.getUser() == null || appointment.getUser().getEmail() == null
                || appointment.getUser().getEmail().isBlank()) {
            log.warn("Skip sending booking email: user email is missing for appointment {}",
                    appointment != null ? appointment.getId() : null);
            return;
        }

        try {
            String to = appointment.getUser().getEmail();
            String subject = "[Nha Khoa An Tâm] Đặt lịch khám thành công (#" + appointment.getId() + ")";
            String html = buildAppointmentEmailHtml(
                    appointment,
                    "ĐẶT LỊCH KHÁM THÀNH CÔNG",
                    "Chúng tôi đã tiếp nhận yêu cầu đặt lịch khám của bạn. Lịch hẹn hiện đang ở trạng thái <strong>Chờ xác nhận (PENDING)</strong>.",
                    "#0284c7"
            );
            sendEmail(to, subject, html);
        } catch (Exception ex) {
            log.error("Async booking email failed for appointment {}: {}", appointment.getId(), ex.getMessage());
        }
    }

    @Async
    @Override
    public void sendAppointmentConfirmedEmail(Appointment appointment) {
        if (appointment == null || appointment.getUser() == null || appointment.getUser().getEmail() == null
                || appointment.getUser().getEmail().isBlank()) {
            log.warn("Skip sending confirmation email: user email is missing for appointment {}",
                    appointment != null ? appointment.getId() : null);
            return;
        }

        try {
            String to = appointment.getUser().getEmail();
            String subject = "[Nha Khoa An Tâm] Xác nhận lịch hẹn khám (#" + appointment.getId() + ")";
            String html = buildAppointmentEmailHtml(
                    appointment,
                    "LỊCH HẸN ĐÃ ĐƯỢC XÁC NHẬN",
                    "Bác sĩ / Quản trị viên đã <strong>xác nhận (CONFIRMED)</strong> lịch hẹn khám của bạn. Vui lòng có mặt trước giờ hẹn 10 phút để được phục vụ tốt nhất.",
                    "#16a34a"
            );
            sendEmail(to, subject, html);
        } catch (Exception ex) {
            log.error("Async confirmation email failed for appointment {}: {}", appointment.getId(), ex.getMessage());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void sendAppointmentNotificationById(Long appointmentId) {
        Appointment appointment = appointmentRepository.findByIdWithDetails(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", "id", appointmentId));

        if (appointment.getUser() == null || appointment.getUser().getEmail() == null
                || appointment.getUser().getEmail().isBlank()) {
            throw new BadRequestException("Bệnh nhân của lịch hẹn #" + appointmentId + " chưa có địa chỉ email trong hệ thống");
        }

        String to = appointment.getUser().getEmail();
        if (appointment.getStatus() == AppointmentStatus.CONFIRMED) {
            String subject = "[Nha Khoa An Tâm] Xác nhận lịch hẹn khám (#" + appointment.getId() + ")";
            String html = buildAppointmentEmailHtml(
                    appointment,
                    "LỊCH HẸN ĐÃ ĐƯỢC XÁC NHẬN",
                    "Bác sĩ / Quản trị viên đã <strong>xác nhận (CONFIRMED)</strong> lịch hẹn khám của bạn. Vui lòng đến đúng giờ hẹn.",
                    "#16a34a"
            );
            sendEmail(to, subject, html);
        } else {
            String subject = "[Nha Khoa An Tâm] Thông tin lịch hẹn khám (#" + appointment.getId() + ")";
            String html = buildAppointmentEmailHtml(
                    appointment,
                    "THÔNG TIN LỊCH HẸN KHÁM",
                    "Đây là thông tin chi tiết lịch hẹn khám của bạn tại Phòng khám Nha Khoa An Tâm (Trạng thái hiện tại: <strong>"
                            + appointment.getStatus() + "</strong>).",
                    "#0284c7"
            );
            sendEmail(to, subject, html);
        }
    }

    private String buildAppointmentEmailHtml(Appointment appointment, String heading, String intro, String accentColor) {
        String patientName = appointment.getUser().getFullname() != null ? appointment.getUser().getFullname() : "Quý khách";
        String doctorName = (appointment.getDoctor() != null && appointment.getDoctor().getUser() != null)
                ? appointment.getDoctor().getUser().getFullname() : "Đang phân công";
        String serviceName = appointment.getService() != null ? appointment.getService().getName() : "Khám nha khoa";
        String dateStr = appointment.getAppointmentDate() != null ? appointment.getAppointmentDate().format(DATE_FORMATTER) : "-";
        String noteStr = (appointment.getNote() != null && !appointment.getNote().isBlank()) ? appointment.getNote() : "Không có";

        return "<div style=\"font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; border: 1px solid #e2e8f0; border-radius: 10px; overflow: hidden;\">"
                + "<div style=\"background: " + accentColor + "; color: #ffffff; padding: 18px 24px;\">"
                + "<h2 style=\"margin: 0; font-size: 18px;\">" + heading + "</h2>"
                + "<p style=\"margin: 4px 0 0; font-size: 13px; opacity: 0.9;\">Phòng khám Nha Khoa An Tâm</p>"
                + "</div>"
                + "<div style=\"padding: 24px; color: #1e293b; font-size: 14px; line-height: 1.6;\">"
                + "<p>Xin chào <strong>" + escapeHtml(patientName) + "</strong>,</p>"
                + "<p>" + intro + "</p>"
                + "<table style=\"width: 100%; border-collapse: collapse; margin: 16px 0; background: #f8fafc; border-radius: 8px;\">"
                + "<tr><td style=\"padding: 10px 14px; font-weight: bold; width: 160px; border-bottom: 1px solid #e2e8f0;\">Mã lịch hẹn:</td>"
                + "<td style=\"padding: 10px 14px; border-bottom: 1px solid #e2e8f0;\">#" + appointment.getId() + "</td></tr>"
                + "<tr><td style=\"padding: 10px 14px; font-weight: bold; border-bottom: 1px solid #e2e8f0;\">Dịch vụ:</td>"
                + "<td style=\"padding: 10px 14px; border-bottom: 1px solid #e2e8f0;\">" + escapeHtml(serviceName) + "</td></tr>"
                + "<tr><td style=\"padding: 10px 14px; font-weight: bold; border-bottom: 1px solid #e2e8f0;\">Bác sĩ phụ trách:</td>"
                + "<td style=\"padding: 10px 14px; border-bottom: 1px solid #e2e8f0;\">" + escapeHtml(doctorName) + "</td></tr>"
                + "<tr><td style=\"padding: 10px 14px; font-weight: bold; border-bottom: 1px solid #e2e8f0;\">Thời gian hẹn:</td>"
                + "<td style=\"padding: 10px 14px; border-bottom: 1px solid #e2e8f0;\"><strong>" + dateStr + "</strong></td></tr>"
                + "<tr><td style=\"padding: 10px 14px; font-weight: bold; border-bottom: 1px solid #e2e8f0;\">Trạng thái:</td>"
                + "<td style=\"padding: 10px 14px; border-bottom: 1px solid #e2e8f0;\"><strong>" + appointment.getStatus() + "</strong></td></tr>"
                + "<tr><td style=\"padding: 10px 14px; font-weight: bold;\">Ghi chú:</td>"
                + "<td style=\"padding: 10px 14px;\">" + escapeHtml(noteStr) + "</td></tr>"
                + "</table>"
                + "<p style=\"margin-top: 20px; color: #64748b; font-size: 12px;\">Trân trọng,<br/>Đội ngũ Phòng khám Nha Khoa An Tâm</p>"
                + "</div></div>";
    }

    private String escapeHtml(String input) {
        if (input == null) return "";
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}

