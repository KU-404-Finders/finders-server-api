package com.finders.external.email.service;

import com.finders.common.exception.EmailDeliveryException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;

@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /**
     * 6자리의 숫자 난수 생성
     */
    public String generateAuthCode() {
        return "%06d".formatted(SECURE_RANDOM.nextInt(1_000_000));
    }

    /**
     * HTML 형식의 메일을 보내기 위해 MimeMessage를 사용합니다.
     * @param toAddress 수신자 (건국대 이메일)
     * @param authCode 생성된 6자리 코드
     */
    public void sendEmail(String toAddress, String authCode) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(toAddress);
            helper.setSubject("[찾을건대] 회원가입 인증번호 안내");

            // 초기 단계이므로 간단한 HTML 문자열로 처리. Thymeleaf 말고
            String content1 = "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; border: 1px solid #ddd; padding: 20px; border-radius: 10px;'>" +
                    "<h2 style='color: #2D3E50;'>안녕하세요, <span style='color: #2196F3;'>찾을건대</span>입니다.</h2>" +
                    "<p style='font-size: 16px; color: #555;'>본인 확인을 위해 아래의 인증번호를 입력해 주세요.</p>" +
                    "<div style='background-color: #f8f9fa; border: 1px solid #eee; padding: 20px; text-align: center; margin: 30px 0;'>" +
                    "   <span style='font-size: 32px; font-weight: bold; letter-spacing: 5px; color: #2196F3;'>" + authCode + "</span>" +
                    "</div>" +
                    "<p style='font-size: 13px; color: #999;'>인증번호는 <strong>5분간</strong> 유효합니다. 만약 본인이 요청하지 않았다면 이 메일을 무시해 주세요.</p>" +
                    "<hr style='border: 0; border-top: 1px solid #eee; margin: 20px 0;'>" +
                    "<p style='font-size: 12px; color: #bbb;'>Team 404-Finders</p>" +
                    "</div>";

            String content2 = "<div style='font-family: \"Pretendard\", Arial, sans-serif; max-width: 600px; margin: 0 auto; border: 1px solid #e0e0e0; padding: 30px; border-radius: 12px; color: #333;'>" +
                    "<h2 style='color: #1F5C21; margin-bottom: 20px;'>안녕하세요, <br/>찾을건대입니다.</h2>" +
                    "<p style='font-size: 16px; line-height: 1.6; color: #555;'>" +
                    "본인 확인을 위해 아래의 <strong>인증번호</strong>를 입력해 주세요." +
                    "</p>" +
                    "<div style='background-color: #f4f7f4; border: 1px solid #1F5C21; padding: 30px; text-align: center; margin: 30px 0; border-radius: 8px;'>" +
                    "   <span style='font-size: 36px; font-weight: bold; letter-spacing: 8px; color: #1F5C21;'>" + authCode + "</span>" +
                    "</div>" +
                    "<div style='background-color: #fff9f9; padding: 15px; border-radius: 6px; margin-bottom: 20px;'>" +
                    "   <p style='font-size: 13px; color: #666; margin: 0;'>" +
                    "   • 인증번호는 <strong style='color: #d32f2f;'>5분간</strong> 유효합니다.<br/>" +
                    "   • 만약 본인이 요청하지 않았다면 이 메일을 무시해 주세요." +
                    "   </p>" +
                    "</div>" +
                    "<hr style='border: 0; border-top: 1px solid #eee; margin: 25px 0;'>" +
                    "<p style='font-size: 12px; color: #999; text-align: center;'>© Team 404-Finders. All rights reserved.</p>" +
                    "</div>";

            helper.setText(content2, true);
            mailSender.send(message);
        } catch (MessagingException e) {
            throw new EmailDeliveryException(
                    "이메일 인증 발송 실패 [단계: MIME_MESSAGE_BUILD] [to: " + toAddress + "] " +
                            "[원인타입: " + e.getClass().getSimpleName() + "] " +
                            "[원인메시지: " + safeMessage(e) + "]",
                    e
            );
        } catch (MailException e) {
            throw new EmailDeliveryException(
                    "이메일 인증 발송 실패 [단계: SMTP_SEND] [to: " + toAddress + "] " +
                            "[원인타입: " + e.getClass().getSimpleName() + "] " +
                            "[원인메시지: " + safeMessage(e) + "]",
                    e
            );
        }
    }

    public void sendPasswordResetCode(String toAddress, String authCode) {
        MimeMessage message = mailSender.createMimeMessage();

        try {
            MimeMessageHelper helper =
                    new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(toAddress);
            helper.setSubject("[찾을건대] 비밀번호 재설정 인증번호");

            String content = """
                <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto;">
                    <h2>비밀번호 재설정 안내</h2>
                    <p>아래 인증번호를 앱에 입력해 주세요.</p>
                    <div style="font-size: 32px; font-weight: bold; letter-spacing: 6px;">
                        %s
                    </div>
                    <p>인증번호는 5분간 유효합니다.</p>
                    <p>본인이 요청하지 않았다면 이 메일을 무시해 주세요.</p>
                </div>
                """.formatted(authCode);

            helper.setText(content, true);
            mailSender.send(message);
        } catch (MessagingException | MailException e) {
            throw new EmailDeliveryException(
                    "비밀번호 재설정 이메일 발송에 실패했습니다.",
                    e
            );
        }
    }

    public void sendPasswordResetCompleted(String toAddress) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setTo(toAddress);
            helper.setSubject("[찾을건대] 비밀번호 변경 완료 안내");
            helper.setText("비밀번호가 변경되었습니다. 새 비밀번호로 다시 로그인해 주세요.\n"
                    + "본인이 변경하지 않았다면 즉시 비밀번호를 다시 재설정하고 학교 이메일 계정의 보안을 확인해 주세요.");
            mailSender.send(message);
        } catch (MessagingException | MailException exception) {
            throw new EmailDeliveryException("비밀번호 변경 안내 이메일 발송에 실패했습니다.", exception);
        }
    }

    private String safeMessage(Throwable throwable) {
        return throwable.getMessage() == null || throwable.getMessage().isBlank()
                ? "메시지 없음"
                : throwable.getMessage();
    }
}
