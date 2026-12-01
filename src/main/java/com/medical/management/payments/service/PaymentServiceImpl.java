package com.medical.management.payments.service;

import com.itextpdf.text.BaseColor;
import com.itextpdf.text.Document;
import com.itextpdf.text.Element;
import com.itextpdf.text.Font;
import com.itextpdf.text.PageSize;
import com.itextpdf.text.Paragraph;
import com.itextpdf.text.Phrase;
import com.itextpdf.text.pdf.BaseFont;
import com.itextpdf.text.pdf.PdfPCell;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfWriter;
import com.medical.management.appointments.entity.Appointment;
import com.medical.management.appointments.repository.AppointmentRepository;
import com.medical.management.common.exception.BadRequestException;
import com.medical.management.common.exception.ResourceNotFoundException;
import com.medical.management.common.response.PageResponse;
import com.medical.management.medicalrecords.entity.MedicalRecord;
import com.medical.management.medicalrecords.repository.MedicalRecordRepository;
import com.medical.management.payments.dto.AppointmentInvoicePreviewResponse;
import com.medical.management.payments.dto.CreateAppointmentInvoiceRequest;
import com.medical.management.payments.dto.PaymentConfirmRequest;
import com.medical.management.payments.dto.PaymentCreateRequest;
import com.medical.management.payments.dto.PaymentResponse;
import com.medical.management.payments.dto.RouteFinancialStatisticsResponse;
import com.medical.management.payments.dto.StageFinancialDetail;
import com.medical.management.payments.entity.Payment;
import com.medical.management.payments.entity.PaymentStatus;
import com.medical.management.payments.repository.PaymentRepository;
import com.medical.management.treatmentroutes.entity.TreatmentRoute;
import com.medical.management.treatmentroutes.repository.TreatmentRouteRepository;
import com.medical.management.treatmentstages.entity.TreatmentStage;
import com.medical.management.treatmentstages.entity.TreatmentStageStatus;
import com.medical.management.treatmentstages.repository.TreatmentStageRepository;
import com.medical.management.users.entity.User;
import com.medical.management.users.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentServiceImpl implements PaymentService {

    private final PaymentRepository paymentRepository;
    private final UserRepository userRepository;
    private final TreatmentStageRepository treatmentStageRepository;
    private final TreatmentRouteRepository treatmentRouteRepository;
    private final AppointmentRepository appointmentRepository;
    private final MedicalRecordRepository medicalRecordRepository;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> getPayments(Long userId, PaymentStatus status, Pageable pageable) {
        Page<Payment> page;
        if (userId != null && status != null) {
            page = paymentRepository.findByUserIdAndStatusWithDetails(userId, status, pageable);
        } else if (userId != null) {
            page = paymentRepository.findByUserId(userId, pageable);
        } else if (status != null) {
            page = paymentRepository.findByStatusWithDetails(status, pageable);
        } else {
            page = paymentRepository.findAllWithDetails(pageable);
        }
        return PageResponse.from(page.map(PaymentResponse::fromEntity));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> getPaymentsByUserId(Long userId, Pageable pageable) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User", "id", userId);
        }
        Page<Payment> page = paymentRepository.findByUserId(userId, pageable);
        return PageResponse.from(page.map(PaymentResponse::fromEntity));
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getPaymentById(Long id) {
        Payment payment = paymentRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "id", id));
        return PaymentResponse.fromEntity(payment);
    }

    @Override
    @Transactional
    public PaymentResponse createPayment(PaymentCreateRequest request) {
        User user = userRepository.findByIdWithRole(request.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", request.getUserId()));

        TreatmentStage treatmentStage = null;
        if (request.getTreatmentStageId() != null) {
            treatmentStage = treatmentStageRepository.findByIdWithRoute(request.getTreatmentStageId())
                    .orElseThrow(() -> new ResourceNotFoundException("TreatmentStage", "id", request.getTreatmentStageId()));
        }

        Payment payment = Payment.builder()
                .user(user)
                .amount(request.getAmount())
                .method(request.getMethod())
                .status(PaymentStatus.PENDING)
                .treatmentStage(treatmentStage)
                .build();

        Payment saved = paymentRepository.save(payment);
        log.info("Payment initiated with ID: {}, amount: {}, method: {}", saved.getId(), saved.getAmount(), saved.getMethod());
        return PaymentResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    public PaymentResponse confirmPayment(Long id, PaymentConfirmRequest request) {
        Payment payment = paymentRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "id", id));

        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            throw new BadRequestException("Payment is already confirmed as SUCCESS");
        }

        if (request.getTransactionRef() == null || request.getTransactionRef().isBlank()) {
            throw new BadRequestException("Valid transaction reference or verification signature is required");
        }

        payment.setStatus(request.getStatus());
        Payment updated = paymentRepository.save(payment);
        log.info("Payment ID: {} status updated to: {} with ref: {}", id, request.getStatus(), request.getTransactionRef());

        return PaymentResponse.fromEntity(updated);
    }

    // =========================================================================
    // FINANCIAL STATISTICS PER TREATMENT ROUTE (CHECK COMPLETED STAGES)
    // =========================================================================

    @Override
    @Transactional(readOnly = true)
    public RouteFinancialStatisticsResponse getRouteStatistics(Long routeId) {
        TreatmentRoute route = treatmentRouteRepository.findById(routeId)
                .orElseThrow(() -> new ResourceNotFoundException("TreatmentRoute", "id", routeId));
        return calculateRouteStatistics(route);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RouteFinancialStatisticsResponse> getAllRouteStatistics() {
        List<TreatmentRoute> routes = treatmentRouteRepository.findAll();
        return routes.stream()
                .map(this::calculateRouteStatistics)
                .collect(Collectors.toList());
    }

    private RouteFinancialStatisticsResponse calculateRouteStatistics(TreatmentRoute route) {
        List<TreatmentStage> stages = treatmentStageRepository.findByTreatmentRouteIdOrderBySequenceOrderAsc(route.getId());
        List<Payment> payments = paymentRepository.findByRouteId(route.getId());

        // Map stageId -> Payment if payment exists specifically for that stage
        Map<Long, Payment> stagePaymentMap = payments.stream()
                .filter(p -> p.getTreatmentStage() != null)
                .collect(Collectors.toMap(
                        p -> p.getTreatmentStage().getId(),
                        Function.identity(),
                        (existing, replacement) -> existing
                ));

        int totalStages = stages.size();
        int completedStages = 0;
        int inProgressStages = 0;
        int pendingStages = 0;

        BigDecimal totalEstimatedCost = BigDecimal.ZERO;
        BigDecimal completedCost = BigDecimal.ZERO;

        List<StageFinancialDetail> stageDetails = new ArrayList<>();

        for (TreatmentStage stage : stages) {
            BigDecimal cost = stage.getCost() != null ? stage.getCost() : BigDecimal.ZERO;
            totalEstimatedCost = totalEstimatedCost.add(cost);

            boolean isCompleted = stage.getStatus() == TreatmentStageStatus.COMPLETED;
            if (isCompleted) {
                completedStages++;
                completedCost = completedCost.add(cost);
            } else if (stage.getStatus() == TreatmentStageStatus.IN_PROGRESS) {
                inProgressStages++;
            } else if (stage.getStatus() == TreatmentStageStatus.PENDING) {
                pendingStages++;
            }

            Payment stagePayment = stagePaymentMap.get(stage.getId());
            boolean isInvoiced = stagePayment != null;

            stageDetails.add(StageFinancialDetail.builder()
                    .stageId(stage.getId())
                    .stageName(stage.getStageName())
                    .sequenceOrder(stage.getSequenceOrder())
                    .status(stage.getStatus())
                    .cost(cost)
                    .delay(stage.getDelay())
                    .appointmentDate(stage.getAppointmentDate())
                    .note(stage.getNote())
                    .isCompleted(isCompleted)
                    .isInvoiced(isInvoiced)
                    .paymentId(stagePayment != null ? stagePayment.getId() : null)
                    .build());
        }

        BigDecimal pendingCost = totalEstimatedCost.subtract(completedCost).max(BigDecimal.ZERO);
        BigDecimal totalInvoicedAmount = payments.stream()
                .map(p -> p.getAmount() != null ? p.getAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalPaidAmount = payments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.SUCCESS)
                .map(p -> p.getAmount() != null ? p.getAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remainingUnpaidAmount = completedCost.subtract(totalPaidAmount).max(BigDecimal.ZERO);

        return RouteFinancialStatisticsResponse.builder()
                .routeId(route.getId())
                .routeTitle(route.getTitle())
                .routeDescription(route.getDescription())
                .totalStages(totalStages)
                .completedStages(completedStages)
                .inProgressStages(inProgressStages)
                .pendingStages(pendingStages)
                .totalEstimatedCost(totalEstimatedCost)
                .completedCost(completedCost)
                .pendingCost(pendingCost)
                .totalInvoicedAmount(totalInvoicedAmount)
                .totalPaidAmount(totalPaidAmount)
                .remainingUnpaidAmount(remainingUnpaidAmount)
                .stages(stageDetails)
                .build();
    }

    // =========================================================================
    // APPOINTMENT INVOICE PREVIEW & GENERATION (CHECK COMPLETED STAGES)
    // =========================================================================

    @Override
    @Transactional(readOnly = true)
    public AppointmentInvoicePreviewResponse previewAppointmentInvoice(Long appointmentId) {
        Appointment appointment = appointmentRepository.findByIdWithDetails(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", "id", appointmentId));

        TreatmentRoute route = resolveTreatmentRouteForAppointment(appointment);
        List<StageFinancialDetail> completedStages = new ArrayList<>();
        BigDecimal uninvoicedCompletedCost = BigDecimal.ZERO;
        Payment existingPayment = null;
        boolean hasUninvoicedCompletedStage = false;

        if (route != null) {
            List<TreatmentStage> stages = treatmentStageRepository.findByTreatmentRouteIdOrderBySequenceOrderAsc(route.getId());
            for (TreatmentStage stage : stages) {
                if (stage.getStatus() == TreatmentStageStatus.COMPLETED) {
                    BigDecimal cost = stage.getCost() != null ? stage.getCost() : BigDecimal.ZERO;

                    Optional<Payment> stagePaymentOpt = paymentRepository
                            .findAllByTreatmentStageIdOrderByIdDesc(stage.getId())
                            .stream()
                            .filter(p -> p.getStatus() == PaymentStatus.SUCCESS || p.getStatus() == PaymentStatus.PENDING)
                            .findFirst();

                    boolean isInvoiced = stagePaymentOpt.isPresent();
                    if (isInvoiced) {
                        if (existingPayment == null) {
                            existingPayment = stagePaymentOpt.get();
                        }
                    } else {
                        hasUninvoicedCompletedStage = true;
                        uninvoicedCompletedCost = uninvoicedCompletedCost.add(cost);
                    }

                    completedStages.add(StageFinancialDetail.builder()
                            .stageId(stage.getId())
                            .stageName(stage.getStageName())
                            .sequenceOrder(stage.getSequenceOrder())
                            .status(stage.getStatus())
                            .cost(cost)
                            .delay(stage.getDelay())
                            .appointmentDate(stage.getAppointmentDate())
                            .note(stage.getNote())
                            .isCompleted(true)
                            .isInvoiced(isInvoiced)
                            .paymentId(stagePaymentOpt.map(Payment::getId).orElse(null))
                            .build());
                }
            }
        }

        BigDecimal servicePrice = (appointment.getService() != null && appointment.getService().getPrice() != null)
                ? appointment.getService().getPrice()
                : BigDecimal.ZERO;

        // Hướng 1:
        // - Nếu có lộ trình điều trị: chỉ gộp các bước COMPLETED chưa xuất hóa đơn (không lấy giá niêm yết dịch vụ).
        // - Nếu không có lộ trình (khám/dịch vụ lẻ): lấy giá niêm yết dịch vụ.
        BigDecimal totalCalculatedAmount = (route != null) ? uninvoicedCompletedCost : servicePrice;
        boolean alreadyInvoiced = (route != null) && !completedStages.isEmpty() && !hasUninvoicedCompletedStage && existingPayment != null;

        return AppointmentInvoicePreviewResponse.builder()
                .appointmentId(appointment.getId())
                .userId(appointment.getUser().getId())
                .patientName(appointment.getUser().getFullname())
                .patientPhone(appointment.getUser().getPhone())
                .doctorName(appointment.getDoctor() != null && appointment.getDoctor().getUser() != null
                        ? appointment.getDoctor().getUser().getFullname() : null)
                .serviceName(appointment.getService() != null ? appointment.getService().getName() : null)
                .servicePrice(servicePrice)
                .treatmentRouteId(route != null ? route.getId() : null)
                .treatmentRouteTitle(route != null ? route.getTitle() : null)
                .completedStages(completedStages)
                .completedStagesTotalCost(uninvoicedCompletedCost)
                .totalCalculatedAmount(totalCalculatedAmount)
                .alreadyInvoiced(alreadyInvoiced)
                .existingPayment(PaymentResponse.fromEntity(existingPayment))
                .build();
    }

    @Override
    @Transactional
    public PaymentResponse createInvoiceForAppointment(Long appointmentId, CreateAppointmentInvoiceRequest request) {
        Appointment appointment = appointmentRepository.findByIdWithDetails(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", "id", appointmentId));

        TreatmentRoute route = resolveTreatmentRouteForAppointment(appointment);

        BigDecimal uninvoicedCompletedCost = BigDecimal.ZERO;
        TreatmentStage stageToAttach = null;
        int uninvoicedStageCount = 0;

        if (request.getTreatmentStageId() != null) {
            stageToAttach = treatmentStageRepository.findByIdWithRoute(request.getTreatmentStageId())
                    .orElseThrow(() -> new ResourceNotFoundException("TreatmentStage", "id", request.getTreatmentStageId()));

            Optional<Payment> existingOpt = paymentRepository
                    .findAllByTreatmentStageIdOrderByIdDesc(stageToAttach.getId())
                    .stream()
                    .filter(p -> p.getStatus() == PaymentStatus.SUCCESS || p.getStatus() == PaymentStatus.PENDING)
                    .findFirst();
            if (existingOpt.isPresent()) {
                Payment existing = existingOpt.get();
                throw new BadRequestException("Giai đoạn '" + stageToAttach.getStageName()
                        + "' đã có hóa đơn (Mã HĐ #" + existing.getId() + " - " + existing.getStatus() + ")");
            }
            uninvoicedCompletedCost = stageToAttach.getCost() != null ? stageToAttach.getCost() : BigDecimal.ZERO;
            uninvoicedStageCount = 1;
        } else if (route != null) {
            List<TreatmentStage> stages = treatmentStageRepository.findByTreatmentRouteIdOrderBySequenceOrderAsc(route.getId());
            for (TreatmentStage stage : stages) {
                if (stage.getStatus() == TreatmentStageStatus.COMPLETED) {
                    boolean alreadyInvoiced = paymentRepository
                            .findAllByTreatmentStageIdOrderByIdDesc(stage.getId())
                            .stream()
                            .anyMatch(p -> p.getStatus() == PaymentStatus.SUCCESS || p.getStatus() == PaymentStatus.PENDING);

                    if (!alreadyInvoiced) {
                        uninvoicedCompletedCost = uninvoicedCompletedCost.add(stage.getCost() != null ? stage.getCost() : BigDecimal.ZERO);
                        stageToAttach = stage;
                        uninvoicedStageCount++;
                    }
                }
            }
        }

        // Determine final amount (Hướng 1)
        BigDecimal finalAmount;
        if (request.getCustomAmount() != null && request.getCustomAmount().compareTo(BigDecimal.ZERO) > 0) {
            finalAmount = request.getCustomAmount();
        } else if (route != null) {
            if (uninvoicedStageCount == 0) {
                throw new BadRequestException("Không có bước COMPLETED nào chưa xuất hóa đơn trong lộ trình '" + route.getTitle() + "'");
            }
            finalAmount = uninvoicedCompletedCost;
        } else if (appointment.getService() != null && appointment.getService().getPrice() != null) {
            finalAmount = appointment.getService().getPrice();
        } else {
            finalAmount = new BigDecimal("1000");
        }

        Payment payment = Payment.builder()
                .user(appointment.getUser())
                .treatmentStage(stageToAttach)
                .amount(finalAmount)
                .method(request.getMethod())
                .status(PaymentStatus.PENDING)
                .build();

        Payment saved = paymentRepository.save(payment);
        log.info("Invoice created with ID: #{} for Appointment #{}, amount: {}, route: {}", 
                saved.getId(), appointmentId, saved.getAmount(), route != null ? route.getTitle() : "N/A");

        return PaymentResponse.fromEntity(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] generateInvoicePdf(Long id) {
        Payment payment = paymentRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "id", id));

        if (payment.getStatus() != PaymentStatus.SUCCESS) {
            throw new BadRequestException("Chỉ có thể xuất hóa đơn PDF khi trạng thái thanh toán là SUCCESS");
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 40, 40, 40, 40);
            PdfWriter.getInstance(document, out);
            document.open();

            BaseFont baseFont = loadVietnameseBaseFont();
            Font titleFont = new Font(baseFont, 18, Font.BOLD, new BaseColor(14, 116, 144));
            Font subtitleFont = new Font(baseFont, 12, Font.BOLD, new BaseColor(30, 41, 59));
            Font labelFont = new Font(baseFont, 10, Font.BOLD, new BaseColor(51, 65, 85));
            Font normalFont = new Font(baseFont, 10, Font.NORMAL, BaseColor.BLACK);
            Font tableHeaderFont = new Font(baseFont, 10, Font.BOLD, BaseColor.WHITE);
            Font totalFont = new Font(baseFont, 13, Font.BOLD, new BaseColor(22, 163, 74));

            Paragraph clinicName = new Paragraph("PHÒNG KHÁM NHA KHOA", titleFont);
            clinicName.setAlignment(Element.ALIGN_CENTER);
            document.add(clinicName);

            Paragraph invoiceTitle = new Paragraph("HÓA ĐƠN THANH TOÁN DỊCH VỤ", subtitleFont);
            invoiceTitle.setAlignment(Element.ALIGN_CENTER);
            invoiceTitle.setSpacingAfter(20);
            document.add(invoiceTitle);

            DecimalFormat currencyFormat = new DecimalFormat("#,###");
            DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            String createdStr = payment.getCreatedAt() != null ? payment.getCreatedAt().format(dtf) : "";

            // Metadata & Customer Table
            PdfPTable infoTable = new PdfPTable(2);
            infoTable.setWidthPercentage(100);
            infoTable.setWidths(new float[]{1.2f, 2.8f});
            infoTable.setSpacingAfter(18);

            addInfoRow(infoTable, "Mã hóa đơn:", "#" + payment.getId(), labelFont, normalFont);
            addInfoRow(infoTable, "Ngày tạo:", createdStr, labelFont, normalFont);
            addInfoRow(infoTable, "Trạng thái:", payment.getStatus().name() + " (Đã thanh toán)", labelFont, normalFont);
            addInfoRow(infoTable, "Phương thức:", payment.getMethod() != null ? payment.getMethod().name() : "-", labelFont, normalFont);

            User customer = payment.getUser();
            if (customer != null) {
                addInfoRow(infoTable, "Khách hàng:", customer.getFullname(), labelFont, normalFont);
                addInfoRow(infoTable, "Số điện thoại:", customer.getPhone() != null ? customer.getPhone() : "-", labelFont, normalFont);
                addInfoRow(infoTable, "Email:", customer.getEmail() != null ? customer.getEmail() : "-", labelFont, normalFont);
            }
            document.add(infoTable);

            // Details Table
            PdfPTable detailTable = new PdfPTable(3);
            detailTable.setWidthPercentage(100);
            detailTable.setWidths(new float[]{0.8f, 3.2f, 1.5f});
            detailTable.setSpacingAfter(16);

            BaseColor headerBg = new BaseColor(14, 116, 144);
            addHeaderCell(detailTable, "STT", tableHeaderFont, headerBg, Element.ALIGN_CENTER);
            addHeaderCell(detailTable, "Nội dung thanh toán", tableHeaderFont, headerBg, Element.ALIGN_LEFT);
            addHeaderCell(detailTable, "Thành tiền (VNĐ)", tableHeaderFont, headerBg, Element.ALIGN_RIGHT);

            String description = "Thanh toán dịch vụ nha khoa";
            if (payment.getTreatmentStage() != null) {
                TreatmentStage stage = payment.getTreatmentStage();
                String routeTitle = stage.getTreatmentRoute() != null ? stage.getTreatmentRoute().getTitle() : "";
                description = routeTitle.isBlank()
                        ? "Giai đoạn điều trị: " + stage.getStageName()
                        : "Phác đồ: " + routeTitle + "\nBước " + stage.getSequenceOrder() + ": " + stage.getStageName();
            }

            addBodyCell(detailTable, "1", normalFont, Element.ALIGN_CENTER);
            addBodyCell(detailTable, description, normalFont, Element.ALIGN_LEFT);
            String formattedAmount = currencyFormat.format(payment.getAmount() != null ? payment.getAmount() : BigDecimal.ZERO) + " VNĐ";
            addBodyCell(detailTable, formattedAmount, normalFont, Element.ALIGN_RIGHT);

            document.add(detailTable);

            Paragraph totalParagraph = new Paragraph("Tổng cộng đã thanh toán: " + formattedAmount, totalFont);
            totalParagraph.setAlignment(Element.ALIGN_RIGHT);
            totalParagraph.setSpacingAfter(30);
            document.add(totalParagraph);

            Paragraph footer = new Paragraph("Cảm ơn quý khách đã tin tưởng và sử dụng dịch vụ tại Phòng khám Nha khoa!", normalFont);
            footer.setAlignment(Element.ALIGN_CENTER);
            document.add(footer);

            document.close();
            return out.toByteArray();
        } catch (Exception ex) {
            log.error("Failed to generate PDF invoice for payment ID: {}", id, ex);
            throw new BadRequestException("Không thể tạo file PDF hóa đơn: " + ex.getMessage());
        }
    }

    private BaseFont loadVietnameseBaseFont() throws Exception {
        String[] fontCandidates = {
                "C:/Windows/Fonts/arial.ttf",
                "C:/Windows/Fonts/tahoma.ttf",
                "C:/Windows/Fonts/times.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
        };
        for (String path : fontCandidates) {
            if (new File(path).exists()) {
                return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            }
        }
        return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
    }

    private void addInfoRow(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell c1 = new PdfPCell(new Phrase(label, labelFont));
        c1.setBorder(PdfPCell.NO_BORDER);
        c1.setPadding(4);
        table.addCell(c1);

        PdfPCell c2 = new PdfPCell(new Phrase(value != null ? value : "-", valueFont));
        c2.setBorder(PdfPCell.NO_BORDER);
        c2.setPadding(4);
        table.addCell(c2);
    }

    private void addHeaderCell(PdfPTable table, String text, Font font, BaseColor bgColor, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(bgColor);
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(8);
        table.addCell(cell);
    }

    private void addBodyCell(PdfPTable table, String text, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(8);
        table.addCell(cell);
    }

    private TreatmentRoute resolveTreatmentRouteForAppointment(Appointment appointment) {
        Optional<MedicalRecord> recordOpt = medicalRecordRepository.findByAppointmentId(appointment.getId());
        if (recordOpt.isPresent() && recordOpt.get().getTreatmentRoute() != null) {
            return recordOpt.get().getTreatmentRoute();
        }
        if (appointment.getUser() != null && appointment.getUser().getId() != null) {
            return medicalRecordRepository
                    .findFirstByUserIdAndTreatmentRouteIsNotNullOrderByIdDesc(appointment.getUser().getId())
                    .map(MedicalRecord::getTreatmentRoute)
                    .orElse(null);
        }
        return null;
    }
}
