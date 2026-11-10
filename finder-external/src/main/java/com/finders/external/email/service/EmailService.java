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

            helper.setText(EmailTemplate.verificationCode("본인 확인", authCode), true);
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

            helper.setText(EmailTemplate.verificationCode("비밀번호 재설정", authCode), true);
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
            helper.setText(EmailTemplate.passwordResetCompleted(), true);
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
