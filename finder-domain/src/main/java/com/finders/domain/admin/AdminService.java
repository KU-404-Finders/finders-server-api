package com.finders.domain.admin;

import com.finders.common.dto.admin.AdminDtos.*;
import com.finders.common.enums.*;
import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.UserRepository;
import com.finders.domain.report.*;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.founditem.service.FoundItemService;
import com.finders.domain.lostitem.service.LostItemService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.*;
import java.util.*;
import java.util.stream.Collectors;

@Service @RequiredArgsConstructor @Transactional(readOnly = true)
public class AdminService {
    private final UserRepository users;
    private final PostReportRepository reports;
    private final FoundItemRepository found;
    private final LostItemRepository lost;
    private final FoundItemService foundService;
    private final LostItemService lostService;
    private final AdminAuditRepository audits;

    private User administrator(String email) {
        var user = users.findByEmail(email).orElseThrow(() -> new AccessDeniedException("관리자 권한이 필요합니다."));
        if (user.getRole() != UserRole.ADMIN || user.isSuspended())
            throw new AccessDeniedException("관리자 권한이 필요합니다.");
        return user;
    }
    private PageRequest page(int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new IllegalArgumentException("page는 0 이상, size는 1~100이어야 합니다.");
        return PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
    }
    private String note(String value) {
        if (value != null && value.length() > 1000) throw new IllegalArgumentException("설명은 1000자 이하여야 합니다.");
        return value == null || value.isBlank() ? null : value.strip();
    }
    private UserView userView(User u) {
        return new UserView(u.getId(), u.getEmail(), u.getName(), u.getRole().name(), u.isSuspended(),
                u.getSuspensionReason(), u.getSuspendedAt(), u.getCreatedAt());
    }
    public UserView me(String email) { return userView(administrator(email)); }
    public Dashboard dashboard(String email) {
        administrator(email);
        return new Dashboard(reports.countByStatus("RECEIVED"), users.count(), lost.count(), found.count());
    }
    public PageResult<ReportView> reports(String email, ReportStatus status, int page, int size) {
        administrator(email);
        Slice<PostReport> rows = status == null ? reports.findAll(page(page, size))
                : reports.findByStatusOrderByIdDesc(status.name(), page(page, size));
        var ids = new HashSet<Long>();
        rows.forEach(r -> { ids.add(r.getReporterId()); ids.add(r.getReportedUserId()); });
        var names = users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, User::getName));
        return new PageResult<>(rows.stream().map(r -> reportView(r, names)).toList(), page, size, rows.hasNext());
    }
    public ReportView report(String email, Long id) {
        administrator(email);
        return reportView(reports.findById(id).orElseThrow(() -> missing("신고")));
    }
    private ReportView reportView(PostReport r) {
        var names = users.findAllById(List.of(r.getReporterId(), r.getReportedUserId())).stream()
                .collect(Collectors.toMap(User::getId, User::getName));
        return reportView(r, names);
    }
    private ReportView reportView(PostReport r, Map<Long, String> names) {
        var action = r.getProcessedAction();
        return new ReportView(r.getId(), r.getReporterId(), names.getOrDefault(r.getReporterId(), "탈퇴한 사용자"),
                r.getReportedUserId(), names.getOrDefault(r.getReportedUserId(), "탈퇴한 사용자"), r.getPostType(),
                r.getPostId(), r.getPostTitle(), r.getReason().getLabel(), r.getReason(), r.getDetail(), r.getStatus(),
                !"RECEIVED".equals(r.getStatus()), action == null ? null : action.getLabel(), action,
                r.getProcessedBy(), r.getProcessedAt(), r.getProcessingNote(), r.getCreatedAt());
    }
    @Transactional
    public ReportView processReport(String email, Long id, AdminReportAction action, String note) {
        var admin = administrator(email);
        if (action == null) throw new IllegalArgumentException("처리 동작이 필요합니다.");
        String explanation = note(note);
        var report = reports.findByIdForUpdate(id).orElseThrow(() -> missing("신고"));
        if (!"RECEIVED".equals(report.getStatus())) {
            if (report.getProcessedAction() == action) return reportView(report);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 다른 동작으로 처리된 신고입니다.");
        }
        switch (action) {
            case DISMISS_REPORT -> { }
            case DELETE_POST -> deletePostIfPresent(report.getPostType(), report.getPostId());
            case SUSPEND_USER -> suspend(admin, report.getReportedUserId(), true, explanation);
        }
        report.process(action, admin.getId(), explanation);
        audits.save(new AdminAudit(admin.getId(), action.name(), "REPORT", report.getId(), report.getPostType(), explanation));
        return reportView(report);
    }
    public PageResult<UserView> users(String email, String keyword, int page, int size) {
        administrator(email);
        if (keyword != null && keyword.length() > 100) throw new IllegalArgumentException("검색어는 100자 이하여야 합니다.");
        var rows = users.searchForAdmin(keyword == null ? "" : keyword.strip(), page(page, size));
        return new PageResult<>(rows.stream().map(this::userView).toList(), page, size, rows.hasNext());
    }
    public UserView user(String email, Long id) {
        administrator(email);
        return userView(users.findById(id).orElseThrow(() -> missing("회원")));
    }
    @Transactional
    public UserView setSuspension(String email, Long id, Boolean suspended, String reason) {
        var admin = administrator(email);
        if (suspended == null) throw new IllegalArgumentException("이용 제한 상태가 필요합니다.");
        return userView(suspend(admin, id, suspended, note(reason)));
    }
    private User suspend(User admin, Long id, boolean suspended, String reason) {
        var target = users.findByIdForModeration(id).orElseThrow(() -> missing("회원"));
        if (target.getId().equals(admin.getId()) || target.getRole() == UserRole.ADMIN)
            throw new AccessDeniedException("본인 또는 관리자 계정은 이용 제한할 수 없습니다.");
        if (target.isSuspended() == suspended) return target;
        target.setSuspension(suspended, reason == null ? "관리자 이용 제한" : reason);
        audits.save(new AdminAudit(admin.getId(), suspended ? "SUSPEND_USER" : "RESTORE_USER", "USER", id, null, reason));
        return target;
    }
    public PageResult<PostView> posts(String email, PostType type, int page, int size) {
        administrator(email);
        if (type == null) throw new IllegalArgumentException("postType이 필요합니다.");
        if (type == PostType.FOUND) {
            var rows = found.findAll(page(page, size));
            return new PageResult<>(rows.stream().map(p -> new PostView(type, p.getId(), p.getTitle(), p.getContent(),
                    p.getUser().getId(), p.getUser().getName(), p.getImageUrl(), p.getItemStatus().name(), p.getCreatedAt())).toList(),
                    page, size, rows.hasNext());
        }
        var rows = lost.findAll(page(page, size));
        return new PageResult<>(rows.stream().map(p -> new PostView(type, p.getId(), p.getTitle(), p.getContent(),
                p.getUser().getId(), p.getUser().getName(), p.getImageUrl(), p.getItemStatus().name(), p.getCreatedAt())).toList(),
                page, size, rows.hasNext());
    }
    @Transactional
    public void deletePost(String email, PostType type, Long id, String note) {
        var admin = administrator(email);
        if (type == null || id == null || id < 1) throw new IllegalArgumentException("게시물 종류와 ID가 필요합니다.");
        String explanation = note(note);
        if (!deletePostIfPresent(type, id)) throw missing("게시물");
        audits.save(new AdminAudit(admin.getId(), "DELETE_POST", "POST", id, type, explanation));
    }
    private boolean deletePostIfPresent(PostType type, Long id) {
        // Reuse the existing storage/comment/matching cleanup under this service's admin authorization.
        if (type == PostType.FOUND) {
            var post = found.findById(id);
            if (post.isEmpty()) return false;
            foundService.delete(post.get().getUser().getEmail(), id);
        } else {
            var post = lost.findById(id);
            if (post.isEmpty()) return false;
            lostService.delete(post.get().getUser().getEmail(), id);
        }
        return true;
    }
    public PageResult<AuditView> audits(String email, int page, int size) {
        administrator(email);
        var rows = audits.findAllByOrderByIdDesc(page(page, size));
        return new PageResult<>(rows.stream().map(AdminAudit::response).toList(), page, size, rows.hasNext());
    }
    private ResponseStatusException missing(String name) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 " + name + "입니다.");
    }
}
