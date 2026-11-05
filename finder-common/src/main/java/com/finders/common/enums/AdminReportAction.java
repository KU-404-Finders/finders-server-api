package com.finders.common.enums;

public enum AdminReportAction {
    DISMISS_REPORT("신고 반려"), DELETE_POST("게시글 삭제"), SUSPEND_USER("사용자 이용 제한");
    private final String label;
    AdminReportAction(String label) { this.label = label; }
    public String getLabel() { return label; }
}
