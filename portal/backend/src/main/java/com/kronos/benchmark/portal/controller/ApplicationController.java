package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.dto.request.ManagementKeyRequest;
import com.kronos.benchmark.portal.dto.request.SaveApplicationRequest;
import com.kronos.benchmark.portal.dto.request.TargetApprovalRequest;
import com.kronos.benchmark.portal.dto.response.ApplicationAccess;
import com.kronos.benchmark.portal.dto.response.ApplicationResponse;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary;
import com.kronos.benchmark.portal.security.CurrentUser;
import com.kronos.benchmark.portal.service.ApplicationService;
import com.kronos.benchmark.portal.service.RunService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/applications")
class ApplicationController {

    private final ApplicationService applications;
    private final RunService runs;

    ApplicationController(ApplicationService applications, RunService runs) {
        this.applications = applications;
        this.runs = runs;
    }

    @GetMapping
    List<ApplicationSummary> findAll(@RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.findAll(user);
    }

    @GetMapping("/{id}")
    ApplicationResponse find(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.find(id, user);
    }

    /** {@code If-None-Match: *} creates, {@code If-Match} with the revision changes. Nothing is overwritten unseen. */
    @PutMapping("/{id}")
    ApplicationResponse save(@PathVariable String id, @Valid @RequestBody SaveApplicationRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String revision,
            @RequestHeader(name = HttpHeaders.IF_NONE_MATCH, required = false) String none,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.save(id, request.configuration(),
                revision == null ? null : revision.replace("\"", ""), "*".equals(none), user);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        runs.deleteApplication(id, user);
    }

    @PutMapping("/{id}/management-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveKey(@PathVariable String id, @Valid @RequestBody ManagementKeyRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        runs.saveKey(id, request.key(), user);
    }

    /** Only for administrators: allows load to the destination of this application. */
    @PutMapping("/{id}/target-approval")
    ApplicationResponse approveTarget(@PathVariable String id, @Valid @RequestBody TargetApprovalRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.approveTarget(id, request.origin(), user);
    }

    @DeleteMapping("/{id}/target-approval")
    ApplicationResponse revokeTarget(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.revokeTarget(id, user);
    }

    /** For the owner and administrators: who else may open the application and start runs of it. */
    @GetMapping("/{id}/access")
    ApplicationAccess access(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.access(id, user);
    }

    @PutMapping("/{id}/access/{email}")
    ApplicationAccess grantAccess(@PathVariable String id, @PathVariable String email,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.grantAccess(id, email, user);
    }

    /** New runs are refused from now on. Runs the person started go on and stay theirs. */
    @DeleteMapping("/{id}/access/{email}")
    ApplicationAccess revokeAccess(@PathVariable String id, @PathVariable String email,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.revokeAccess(id, email, user);
    }
}
