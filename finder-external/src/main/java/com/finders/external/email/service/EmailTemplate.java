package com.finders.external.email.service;

import org.springframework.web.util.HtmlUtils;

/** 회원가입 메일의 기존 디자인을 모든 계정 안내 메일에서 공유한다. */
final class EmailTemplate {

    private EmailTemplate() {
    }

    static String verificationCode(String purpose, String authCode) {
        String content = """
                <p style='font-size: 16px; line-height: 1.6; color: #555;'>
                    %s을 위해 아래의 <strong>인증번호</strong>를 입력해 주세요.
                </p>
                <div style='background-color: #f4f7f4; border: 1px solid #1F5C21; padding: 30px; text-align: center; margin: 30px 0; border-radius: 8px;'>
                    <span style='font-size: 36px; font-weight: bold; letter-spacing: 8px; color: #1F5C21;'>%s</span>
                </div>
                """.formatted(HtmlUtils.htmlEscape(purpose), HtmlUtils.htmlEscape(authCode));

        String notice = """
                • 인증번호는 <strong style='color: #d32f2f;'>5분간</strong> 유효합니다.<br/>
                • 만약 본인이 요청하지 않았다면 이 메일을 무시해 주세요.
                """;
        return layout(content, notice);
    }

    static String passwordResetCompleted() {
        String content = """
                <p style='font-size: 16px; line-height: 1.6; color: #555;'>
                    비밀번호가 변경되었습니다. 새 비밀번호로 다시 로그인해 주세요.
                </p>
                """;
        String notice = """
                본인이 변경하지 않았다면 즉시 비밀번호를 다시 재설정하고 학교 이메일 계정의 보안을 확인해 주세요.
                """;
        return layout(content, notice);
    }

    private static String layout(String content, String notice) {
        return """
                <div style='font-family: "Pretendard", Arial, sans-serif; max-width: 600px; margin: 0 auto; border: 1px solid #e0e0e0; padding: 30px; border-radius: 12px; color: #333;'>
                    <h2 style='color: #1F5C21; margin-bottom: 20px;'>안녕하세요, <br/>찾을건대입니다.</h2>
                    %s
                    <div style='background-color: #fff9f9; padding: 15px; border-radius: 6px; margin-bottom: 20px;'>
                        <p style='font-size: 13px; color: #666; margin: 0;'>%s</p>
                    </div>
                    <hr style='border: 0; border-top: 1px solid #eee; margin: 25px 0;'>
                    <p style='font-size: 12px; color: #999; text-align: center;'>© Team 404-Finders. All rights reserved.</p>
                </div>
                """.formatted(content, notice);
    }
}
