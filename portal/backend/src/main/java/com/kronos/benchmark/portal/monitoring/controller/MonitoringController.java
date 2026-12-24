package com.kronos.benchmark.portal.monitoring.controller;

import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import com.kronos.benchmark.portal.monitoring.dto.ConfirmationRequest;
import com.kronos.benchmark.portal.monitoring.dto.HostingRequest;
import com.kronos.benchmark.portal.monitoring.dto.MonitoringResponse;
import com.kronos.benchmark.portal.monitoring.dto.MonitoringSettingsRequest;
import com.kronos.benchmark.portal.monitoring.dto.ProjectApprovalRequest;
import com.kronos.benchmark.portal.monitoring.service.MonitoringService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The monitoring of one application, for its owner and administrators. Required for official runs (decision 108). */
@RestController
@RequestMapping("/api/applications/{id}/monitoring")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class MonitoringController {

    private final MonitoringService monitoring;

    @GetMapping
    public MonitoringResponse find(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.find(id, user);
    }

    @PutMapping
    public MonitoringResponse save(@PathVariable String id, @Valid @RequestBody MonitoringSettingsRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.save(id, new MonitoringTarget(request.projectId(), request.resources()), user);
    }

    @DeleteMapping
    public MonitoringResponse turnOff(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.turnOff(id, user);
    }

    /** Only for administrators: allows Kronos to read in this project for the owner of the application. */
    @PutMapping("/approval")
    public MonitoringResponse approve(@PathVariable String id, @Valid @RequestBody ProjectApprovalRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.approve(id, request.projectId(), user);
    }

    @DeleteMapping("/approval")
    public MonitoringResponse withdraw(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.withdraw(id, user);
    }

    @PostMapping("/check")
    public MonitoringResponse check(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.check(id, user);
    }

    /** Where the application runs, and what in its project does not serve it (decision 108). */
    @PutMapping("/hosting")
    public MonitoringResponse hosting(@PathVariable String id, @Valid @RequestBody HostingRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.saveHosting(id, request, user);
    }

    /** That the named resources serve all of the application's requests, and which kinds it does not use. */
    @PostMapping("/confirmation")
    public MonitoringResponse confirm(@PathVariable String id,
            @Valid @RequestBody(required = false) ConfirmationRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.confirm(id, request == null || request.notUsed() == null ? List.of() : request.notUsed(),
                user);
    }

    /** Only for administrators: the application runs outside Google Cloud, so no evidence is possible. */
    @PutMapping("/outside-approval")
    public MonitoringResponse approveOutside(@PathVariable String id,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.approveOutside(id, user);
    }

    @DeleteMapping("/outside-approval")
    public MonitoringResponse withdrawOutside(@PathVariable String id,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return monitoring.withdrawOutside(id, user);
    }
}
