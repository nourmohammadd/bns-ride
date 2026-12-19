package com.bns.bnsride.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final JavaMailSender mailSender;
    private final String from;
    private final boolean devLogOtp;

    public EmailService(JavaMailSender mailSender,
                        @Value("${spring.mail.username}") String from,
                        @Value("${app.dev-log-otp:false}") boolean devLogOtp) {
        this.mailSender = mailSender;
        this.from = from;
        this.devLogOtp = devLogOtp;
    }

    public void sendVerificationCode(String to, String code) {
        if (devLogOtp) {
            log.info("DEV ONLY - verification code for {}: {}", to, code);
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject("BNS Ride - verification code");
            message.setText("Your BNS Ride verification code is: " + code
                    + "\n\nIt expires in 10 minutes."
                    + "\nIf you did not create an account, ignore this email.");
            mailSender.send(message);
        } catch (Exception e) {
            log.error("Failed to send verification email to {}: {}", to, e.getMessage());
        }
    }

        public void sendResetCode(String to, String code) {
        if (devLogOtp) {
            log.info("DEV ONLY - password reset code for {}: {}", to, code);
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject("BNS Ride - password reset code");
            message.setText("Your BNS Ride password reset code is: " + code
                    + "\n\nIt expires in 10 minutes."
                    + "\nIf you did not ask to reset your password, ignore this email.");
            mailSender.send(message);
        } catch (Exception e) {
            log.error("Failed to send reset email to {}: {}", to, e.getMessage());
        }
    }
}