package com.finders.external.email.service;

import com.finders.common.exception.EmailDeliveryException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Properties;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EmailServiceTest {
    private final JavaMailSender sender = mock(JavaMailSender.class);
    private final EmailService emails = new EmailService(sender);
    private static final String ADDRESS = "student@konkuk.ac.kr";

    @BeforeEach
    void prepare() {
        when(sender.createMimeMessage()).thenAnswer(invocation ->
                new MimeMessage(Session.getInstance(new Properties())));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void verificationEmailsShareDesignButKeepSubjectPurposeAndLeadingZero(boolean reset) throws Exception {
        if (reset) emails.sendPasswordResetCode(ADDRESS, "012345");
        else emails.sendEmail(ADDRESS, "012345");

        MimeMessage message = sentMessage();
        assertThat(message.getSubject()).isEqualTo(reset
                ? "[찾을건대] 비밀번호 재설정 인증번호" : "[찾을건대] 회원가입 인증번호 안내");
        assertThat(message.getAllRecipients()).hasSize(1);
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo(ADDRESS);
        String html = htmlBody(message);
        assertSharedDesign(html);
        assertThat(html).contains(reset ? "비밀번호 재설정을 위해" : "본인 확인을 위해",
                "012345", "letter-spacing: 8px", "5분간", "본인이 요청하지 않았다면");
    }

    @Test
    void completionEmailUsesSameHtmlDesignWithoutCodeOrExpiryInstructions() throws Exception {
        emails.sendPasswordResetCompleted(ADDRESS);
        MimeMessage message = sentMessage();
        assertThat(message.getSubject()).isEqualTo("[찾을건대] 비밀번호 변경 완료 안내");
        String html = htmlBody(message);
        assertSharedDesign(html);
        assertThat(html).contains("비밀번호가 변경되었습니다.", "새 비밀번호로 다시 로그인해 주세요.",
                "본인이 변경하지 않았다면", "학교 이메일 계정의 보안을 확인해 주세요.");
        assertThat(html).doesNotContain("인증번호", "5분간", "letter-spacing");
    }

    @Test
    void dynamicTemplateValuesAreEscapedInsteadOfBecomingHtml() {
        String html = EmailTemplate.verificationCode("<script>purpose</script>", "<b>012345</b>");
        assertThat(html).contains("&lt;script&gt;purpose&lt;/script&gt;", "&lt;b&gt;012345&lt;/b&gt;")
                .doesNotContain("<script>", "<b>012345</b>");
    }

    @ParameterizedTest
    @EnumSource(EmailKind.class)
    void deliveryFailuresKeepExistingExceptionContract(EmailKind kind) {
        doThrow(new MailSendException("test-only failure")).when(sender).send(any(MimeMessage.class));
        assertThatThrownBy(() -> send(kind)).isInstanceOf(EmailDeliveryException.class);
    }

    private void send(EmailKind kind) {
        switch (kind) {
            case SIGNUP -> emails.sendEmail(ADDRESS, "012345");
            case RESET -> emails.sendPasswordResetCode(ADDRESS, "012345");
            case COMPLETED -> emails.sendPasswordResetCompleted(ADDRESS);
        }
    }

    private MimeMessage sentMessage() throws Exception {
        var message = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(message.capture());
        // 실제 SMTP 발송 직전처럼 MIME Content-Type 헤더를 확정한다.
        message.getValue().saveChanges();
        return message.getValue();
    }

    private String htmlBody(Part part) throws Exception {
        if (part.isMimeType("text/html")) return (String) part.getContent();
        if (part.getContent() instanceof Multipart multipart) {
            for (int index = 0; index < multipart.getCount(); index++) {
                String body = htmlBody(multipart.getBodyPart(index));
                if (body != null) return body;
            }
        }
        return null;
    }

    private void assertSharedDesign(String html) {
        assertThat(html).isNotNull().contains("#1F5C21", "max-width: 600px", "border-radius: 12px",
                "Pretendard", "찾을건대입니다.", "background-color: #fff9f9", "© Team 404-Finders.");
    }

    enum EmailKind { SIGNUP, RESET, COMPLETED }
}
