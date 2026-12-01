package com.medical.management.chat.service;

import com.medical.management.appointments.entity.Appointment;
import com.medical.management.appointments.repository.AppointmentRepository;
import com.medical.management.chat.dto.ChatMessageDto;
import com.medical.management.chat.dto.ChatRequest;
import com.medical.management.chat.dto.ChatResponse;
import com.medical.management.common.exception.BadRequestException;
import com.medical.management.config.AiConfig;
import com.medical.management.doctors.entity.Doctor;
import com.medical.management.doctors.repository.DoctorRepository;
import com.medical.management.medicalrecords.entity.MedicalRecord;
import com.medical.management.medicalrecords.repository.MedicalRecordRepository;
import com.medical.management.payments.entity.Payment;
import com.medical.management.payments.repository.PaymentRepository;
import com.medical.management.services.entity.MedicalService;
import com.medical.management.services.repository.MedicalServiceRepository;
import com.medical.management.treatmentroutes.entity.TreatmentRoute;
import com.medical.management.treatmentstages.entity.TreatmentStage;
import com.medical.management.treatmentstages.repository.TreatmentStageRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.text.DecimalFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
public class ChatServiceImpl implements ChatService {

    private final AiConfig aiConfig;
    private final RestTemplate restTemplate;
    private final MedicalServiceRepository medicalServiceRepository;
    private final DoctorRepository doctorRepository;
    private final AppointmentRepository appointmentRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final TreatmentStageRepository treatmentStageRepository;
    private final PaymentRepository paymentRepository;

    public ChatServiceImpl(
            AiConfig aiConfig,
            @Qualifier("aiRestTemplate") RestTemplate restTemplate,
            MedicalServiceRepository medicalServiceRepository,
            DoctorRepository doctorRepository,
            AppointmentRepository appointmentRepository,
            MedicalRecordRepository medicalRecordRepository,
            TreatmentStageRepository treatmentStageRepository,
            PaymentRepository paymentRepository) {
        this.aiConfig = aiConfig;
        this.restTemplate = restTemplate;
        this.medicalServiceRepository = medicalServiceRepository;
        this.doctorRepository = doctorRepository;
        this.appointmentRepository = appointmentRepository;
        this.medicalRecordRepository = medicalRecordRepository;
        this.treatmentStageRepository = treatmentStageRepository;
        this.paymentRepository = paymentRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public ChatResponse chat(Long userId, String userFullname, ChatRequest request) {
        String systemPrompt = buildSystemPrompt(userId, userFullname);

        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));

        if (request.getHistory() != null && !request.getHistory().isEmpty()) {
            List<ChatMessageDto> history = request.getHistory();
            int start = Math.max(0, history.size() - 6);
            for (int i = start; i < history.size(); i++) {
                ChatMessageDto msg = history.get(i);
                if (msg.getRole() != null && msg.getContent() != null && !msg.getContent().isBlank()) {
                    String role = "assistant".equalsIgnoreCase(msg.getRole()) ? "assistant" : "user";
                    messages.add(Map.of("role", role, "content", msg.getContent()));
                }
            }
        }

        messages.add(Map.of("role", "user", "content", request.getMessage().trim()));

        Map<String, Object> body = new HashMap<>();
        body.put("model", aiConfig.getModel());
        body.put("messages", messages);
        body.put("temperature", 0.4);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(aiConfig.getApiKey());

        try {
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            @SuppressWarnings("rawtypes")
            ResponseEntity<Map> response = restTemplate.postForEntity(aiConfig.getApiUrl(), entity, Map.class);

            String reply = extractReply(response.getBody());
            return ChatResponse.builder().reply(reply).build();
        } catch (RestClientException ex) {
            log.error("Failed to call Gemini LLM API", ex);
            throw new BadRequestException("Trợ lý AI hiện đang bận hoặc không thể kết nối. Vui lòng thử lại sau.");
        }
    }

    @SuppressWarnings("unchecked")
    private String extractReply(Map<String, Object> responseBody) {
        if (responseBody == null) {
            return "Xin lỗi, tôi chưa nhận được phản hồi từ hệ thống AI.";
        }
        Object choicesObj = responseBody.get("choices");
        if (choicesObj instanceof List<?> choices && !choices.isEmpty()) {
            Object first = choices.get(0);
            if (first instanceof Map<?, ?> firstMap) {
                Object messageObj = firstMap.get("message");
                if (messageObj instanceof Map<?, ?> messageMap) {
                    Object content = messageMap.get("content");
                    if (content != null) {
                        return content.toString().trim();
                    }
                }
            }
        }
        return "Xin lỗi, tôi không thể xử lý câu trả lời lúc này.";
    }

    private String buildSystemPrompt(Long userId, String userFullname) {
        DecimalFormat currencyFormat = new DecimalFormat("#,###");
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

        StringBuilder sb = new StringBuilder();
        sb.append("Bạn là Trợ lý AI chính thức của Phòng khám Nha Khoa An Tâm.\n");
        sb.append("Nhiệm vụ: Hỗ trợ bệnh nhân trả lời các câu hỏi về dịch vụ, bác sĩ, cách sử dụng hệ thống và tra cứu thông tin cá nhân (lịch hẹn, lộ trình điều trị, hóa đơn) một cách thân thiện, chính xác bằng tiếng Việt.\n");
        sb.append("QUY TẮC BẮT BUỘC:\n");
        sb.append("- Chỉ trả lời dựa trên dữ liệu được cung cấp bên dưới. Không tự bịa giá tiền, lịch hẹn hoặc tên bác sĩ không có trong dữ liệu.\n");
        sb.append("- Nếu không có thông tin, hãy nói rõ chưa có dữ liệu và hướng dẫn bệnh nhân liên hệ lễ tân phòng khám.\n");
        sb.append("- Trả lời ngắn gọn, rõ ràng, dễ hiểu.\n\n");

        sb.append("=== HƯỚNG DẪN SỬ DỤNG HỆ THỐNG CHO BỆNH NHÂN ===\n");
        sb.append("- Đặt lịch khám: Vào menu 'Đặt lịch khám' (/patient/booking), chọn bác sĩ, dịch vụ và khung giờ (hệ thống tự chặn trùng lịch trong vòng 30 phút).\n");
        sb.append("- Xem lịch hẹn: Vào menu 'Lịch hẹn của tôi' (/patient/appointments) để xem trạng thái (PENDING: Chờ xác nhận, CONFIRMED: Đã xác nhận, COMPLETED: Đã hoàn thành, CANCELLED: Đã hủy).\n");
        sb.append("- Theo dõi lộ trình điều trị: Vào menu 'Lộ trình điều trị' (/patient/treatment-routes) để xem các bước điều trị và tiến độ.\n");
        sb.append("- Xem hồ sơ bệnh án: Vào menu 'Hồ sơ bệnh án' (/patient/medical-records).\n");
        sb.append("- Thanh toán & Xuất hóa đơn PDF: Vào menu 'Thanh toán & Hóa đơn' (/patient/payments). Các hóa đơn có trạng thái SUCCESS đều có nút 'Xuất hóa đơn' để xem và tải file PDF.\n");
        sb.append("- Phương thức thanh toán hỗ trợ: CASH (Tiền mặt), BANK_TRANSFER (Chuyển khoản), CREDIT_CARD, VNPAY, MOMO.\n\n");

        sb.append("=== DANH MỤC DỊCH VỤ & BẢNG GIÁ ===\n");
        List<MedicalService> services = medicalServiceRepository.findAll();
        if (services.isEmpty()) {
            sb.append("- Chưa có dịch vụ nào.\n");
        } else {
            for (MedicalService s : services) {
                sb.append("- ").append(s.getName())
                  .append(" | Giá: ").append(s.getPrice() != null ? currencyFormat.format(s.getPrice()) + " VNĐ" : "Liên hệ");
                if (s.getDescription() != null && !s.getDescription().isBlank()) {
                    sb.append(" | Mô tả: ").append(s.getDescription());
                }
                sb.append("\n");
            }
        }
        sb.append("\n");

        sb.append("=== ĐỘI NGŨ BÁC SĨ ===\n");
        List<Doctor> doctors = doctorRepository.searchDoctors(null, PageRequest.of(0, 50)).getContent();
        if (doctors.isEmpty()) {
            sb.append("- Chưa có danh sách bác sĩ.\n");
        } else {
            for (Doctor d : doctors) {
                String docName = d.getUser() != null ? d.getUser().getFullname() : "Bác sĩ #" + d.getId();
                sb.append("- ").append(docName)
                  .append(" | Chuyên khoa: ").append(d.getSpecialization())
                  .append(" | Kinh nghiệm: ").append(d.getExperienceYears()).append(" năm\n");
            }
        }
        sb.append("\n");

        sb.append("=== THÔNG TIN CÁ NHÂN CỦA BỆNH NHÂN ĐANG HỎI (").append(userFullname != null ? userFullname : "User #" + userId).append(") ===\n");

        List<Appointment> appointments = appointmentRepository
                .findByUserId(userId, PageRequest.of(0, 8, Sort.by("appointmentDate").descending()))
                .getContent();
        sb.append("1. Lịch hẹn gần đây:\n");
        if (appointments.isEmpty()) {
            sb.append("   - Chưa có lịch hẹn nào.\n");
        } else {
            for (Appointment a : appointments) {
                String docName = (a.getDoctor() != null && a.getDoctor().getUser() != null)
                        ? a.getDoctor().getUser().getFullname() : "-";
                String svcName = a.getService() != null ? a.getService().getName() : "-";
                String dateStr = a.getAppointmentDate() != null ? a.getAppointmentDate().format(dtf) : "-";
                sb.append("   - Lịch #").append(a.getId())
                  .append(" | Ngày: ").append(dateStr)
                  .append(" | Dịch vụ: ").append(svcName)
                  .append(" | Bác sĩ: ").append(docName)
                  .append(" | Trạng thái: ").append(a.getStatus()).append("\n");
            }
        }

        Optional<MedicalRecord> activeRouteRecord = medicalRecordRepository
                .findFirstByUserIdAndTreatmentRouteIsNotNullOrderByIdDesc(userId);
        sb.append("2. Lộ trình điều trị hiện tại:\n");
        if (activeRouteRecord.isEmpty()) {
            sb.append("   - Hiện chưa có lộ trình điều trị đang hoạt động.\n");
        } else {
            TreatmentRoute route = activeRouteRecord.get().getTreatmentRoute();
            sb.append("   - Phác đồ #").append(route.getId()).append(": ").append(route.getTitle()).append("\n");
            List<TreatmentStage> stages = treatmentStageRepository.findByTreatmentRouteIdOrderBySequenceOrderAsc(route.getId());
            for (TreatmentStage st : stages) {
                sb.append("     + Bước ").append(st.getSequenceOrder()).append(": ").append(st.getStageName())
                  .append(" | Trạng thái: ").append(st.getStatus())
                  .append(" | Chi phí: ").append(st.getCost() != null ? currencyFormat.format(st.getCost()) + " VNĐ" : "0 VNĐ")
                  .append("\n");
            }
        }

        List<Payment> payments = paymentRepository
                .findByUserId(userId, PageRequest.of(0, 8, Sort.by("createdAt").descending()))
                .getContent();
        sb.append("3. Hóa đơn thanh toán gần đây:\n");
        if (payments.isEmpty()) {
            sb.append("   - Chưa có hóa đơn thanh toán nào.\n");
        } else {
            for (Payment p : payments) {
                String amt = p.getAmount() != null ? currencyFormat.format(p.getAmount()) + " VNĐ" : "0 VNĐ";
                sb.append("   - Hóa đơn #").append(p.getId())
                  .append(" | Số tiền: ").append(amt)
                  .append(" | Phương thức: ").append(p.getMethod())
                  .append(" | Trạng thái: ").append(p.getStatus()).append("\n");
            }
        }

        return sb.toString();
    }
}

