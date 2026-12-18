package com.rms.iam.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class CompanyApprovalEmailService {

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public CompanyApprovalEmailService(
            JavaMailSender mailSender,
            @Value("${rms.mail.from:}") String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    public void sendCompanyApproval(String recipient, String companyName) {
        send(recipient, "Doanh nghiệp của bạn đã được duyệt trên RMS",
                "Xin chào,\n\nDoanh nghiệp " + companyName
                        + " đã được SYS_ADMIN phê duyệt. Tài khoản HR_ADMIN của bạn đã được kích hoạt."
                        + "\n\nBạn có thể đăng nhập lại bằng email và mật khẩu đã đăng ký."
                        + "\n\nTrân trọng,\nRecruitment System");
    }

    public void sendCompanyRejection(String recipient, String companyName, String reason) {
        String reasonParagraph = StringUtils.hasText(reason) ? "\n\nLý do từ chối: " + reason : "";
        send(recipient, "Đăng ký doanh nghiệp của bạn đã bị từ chối trên RMS",
                "Xin chào,\n\nYêu cầu đăng ký doanh nghiệp " + companyName
                        + " trên RMS đã bị từ chối. Tài khoản doanh nghiệp chưa được kích hoạt."
                        + reasonParagraph
                        + "\n\nBạn có thể cập nhật thông tin và đăng ký lại bằng địa chỉ email này."
                        + "\n\nTrân trọng,\nRecruitment System");
    }

    private void send(String recipient, String subject, String body) {
        if (!StringUtils.hasText(fromAddress)) {
            throw new IllegalStateException("SMTP_FROM must be configured with a verified sender email address");
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("Recruitment System <" + fromAddress.trim() + ">");
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(body);
        mailSender.send(message);
    }
}
