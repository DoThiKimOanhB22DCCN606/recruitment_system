package com.rms.offer.service;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import com.rms.common.exception.ErrorCode;
import com.rms.common.exception.RmsException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.rms.offer.client.OfferEmailContextClient.Context;
import com.rms.offer.entity.Offer;

@Service
public class OfferEmailService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(OfferEmailService.class);
    private final JavaMailSender sender;
    private final String systemEmail;

    public OfferEmailService(JavaMailSender sender, @Value("${rms.mail.from:}") String systemEmail) {
        this.sender = sender;
        this.systemEmail = systemEmail;
    }

    public void send(Offer offer, Context context) {
        String from = address(systemEmail, "Email gửi thư của hệ thống");
        String to = address(context.candidateEmail(), "Email ứng viên");
        String candidate = value(context.candidateName(), "bạn");
        String title = header(context.jobTitle(), "Vị trí tuyển dụng");
        String company = header(context.companyName(), "Bộ phận Tuyển dụng");
        String currency = value(offer.getCurrency(), "VND");
        String start = offer.getStartDate() == null ? "Theo thỏa thuận" : offer.getStartDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("vi-VN")));
        String expiry = offer.getExpiryDate() == null ? "Không ghi rõ" : offer.getExpiryDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("vi-VN")));
        String notes = StringUtils.hasText(offer.getNotes()) ? "\n\nGhi chú thêm: " + offer.getNotes().trim() : "";
        SimpleMailMessage mail = new SimpleMailMessage();
        try {
            mail.setFrom(new InternetAddress(from, company, StandardCharsets.UTF_8.name()).toString());
        } catch (UnsupportedEncodingException ex) {
            throw new IllegalStateException("Không thể mã hóa tên doanh nghiệp", ex);
        }
        mail.setReplyTo(from);
        mail.setTo(to);
        mail.setSubject("Thư mời nhận việc – " + title + " tại " + company);
        mail.setText("Chào " + candidate + ",\n\n"
                + "Chúc mừng bạn đã vượt qua các vòng tuyển chọn cho vị trí " + title + " tại " + company
                + ". Chúng tôi trân trọng mời bạn gia nhập đội ngũ với các thông tin sau:\n\n"
                + "Mức lương đề xuất: " + offer.getProposedSalary().toPlainString() + " " + currency + "\n"
                + "Ngày dự kiến bắt đầu: " + start + "\n"
                + "Hạn phản hồi thư mời: " + expiry + notes + "\n\n"
                + "Vui lòng đăng nhập vào hệ thống để xem chi tiết và phản hồi thư mời trước hạn nêu trên. "
                + "Nếu cần trao đổi thêm, bạn có thể trả lời email này.\n\n"
                + "Mong sớm được chào đón bạn tại " + company + ".\n\n"
                + "Trân trọng,\nBộ phận Tuyển dụng\n" + company);
        try {
            sender.send(mail);
        } catch (MailException ex) {
            log.error("Could not send offer email for offerId={}: {}", offer.getId(), ex.getMessage());
            throw new RmsException(ErrorCode.ERR_SERVICE_UNAVAILABLE,
                    "Không gửi được thư mời. Hãy kiểm tra cấu hình gửi thư của hệ thống.", ex);
        }
    }

    private String header(String raw, String fallback) {
        return value(raw, fallback).replaceAll("[\\r\\n]+", " ");
    }

    private String address(String raw, String label) {
        if (!StringUtils.hasText(raw)) {
            throw new RmsException(ErrorCode.ERR_VALIDATION_FAILED, label + " chưa được thiết lập.");
        }
        String email = raw.trim();
        try {
            InternetAddress parsed = new InternetAddress(email, true);
            if (!email.equals(parsed.getAddress()) || parsed.isGroup() || raw.contains("\r") || raw.contains("\n")) {
                throw new AddressException();
            }
            return email;
        } catch (AddressException ex) {
            throw new RmsException(ErrorCode.ERR_VALIDATION_FAILED, label + " không hợp lệ.");
        }
    }

    private String value(String value, String fallback) { return StringUtils.hasText(value) ? value.trim() : fallback; }
}
