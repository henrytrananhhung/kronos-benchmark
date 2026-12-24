package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.dto.request.ParticipantChangeRequest;
import com.kronos.benchmark.portal.dto.response.AccessChangeResponse;
import com.kronos.benchmark.portal.dto.response.AdminAccessResponse;
import com.kronos.benchmark.portal.dto.response.AuditLine;
import com.kronos.benchmark.portal.security.CurrentUser;
import com.kronos.benchmark.portal.service.AdminService;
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

/** Only for administrators: participant access and the audit (decision 107). */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class AdminController {

    private final AdminService admin;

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
}
