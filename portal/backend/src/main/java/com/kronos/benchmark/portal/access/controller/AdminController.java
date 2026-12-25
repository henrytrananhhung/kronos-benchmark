package com.kronos.benchmark.portal.access.controller;

import com.kronos.benchmark.portal.access.dto.AccessChangeResponse;
import com.kronos.benchmark.portal.access.dto.AdminAccessResponse;
import com.kronos.benchmark.portal.access.dto.AuditLine;
import com.kronos.benchmark.portal.access.dto.ParticipantChangeRequest;
import com.kronos.benchmark.portal.access.model.StopAnswer;
import com.kronos.benchmark.portal.access.service.AdminService;
import com.kronos.benchmark.portal.access.service.StopService;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Only for administrators: participant access and the audit (decision 107), and stopping Kronos (decision 112). */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class AdminController {

    private final AdminService admin;
    private final StopService stops;

    @GetMapping("/access")
    public AdminAccessResponse access(@RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return admin.access(user);
    }

    @PostMapping("/access/changes")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AccessChangeResponse change(@Valid @RequestBody ParticipantChangeRequest change,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return admin.change(change, user);
    }

    @GetMapping("/access/changes/{changeId}")
    public AccessChangeResponse change(@PathVariable String changeId,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return admin.change(changeId, user);
    }

    @GetMapping("/audit")
    public List<AuditLine> audit(@RequestParam(defaultValue = "30") int days, @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return admin.audit(days, actor, action, user);
    }

    @GetMapping("/stop")
    public StopAnswer stopAnswer(@RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return stops.answer(user);
    }

    /** Answers when the VM has decided. */
    @PostMapping("/stop")
    public StopAnswer stop(@RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return stops.stop(user);
    }
}
