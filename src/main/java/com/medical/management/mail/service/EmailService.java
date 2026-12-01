package com.medical.management.mail.service;

import com.medical.management.appointments.entity.Appointment;

public interface EmailService {

    void sendEmail(String to, String subject, String htmlContent);

    void sendAppointmentCreatedEmail(Appointment appointment);

    void sendAppointmentConfirmedEmail(Appointment appointment);

    void sendAppointmentNotificationById(Long appointmentId);
}

