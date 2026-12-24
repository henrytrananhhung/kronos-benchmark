package com.kronos.benchmark.portal.application.controller;

import com.kronos.benchmark.portal.application.dto.AccessRequest;
import com.kronos.benchmark.portal.application.dto.ApplicationAccess;
import com.kronos.benchmark.portal.application.dto.ApplicationResponse;
import com.kronos.benchmark.portal.application.dto.ApplicationSummary;
import com.kronos.benchmark.portal.application.dto.ManagementKeyRequest;
import com.kronos.benchmark.portal.application.dto.RoleRequest;
import com.kronos.benchmark.portal.application.dto.SaveApplicationRequest;
import com.kronos.benchmark.portal.application.dto.TargetApprovalRequest;
import com.kronos.benchmark.portal.application.service.ApplicationService;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import com.kronos.benchmark.portal.run.service.RunService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/applications")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ApplicationController {

    private final ApplicationService applications;
    private final RunService runs;

    @GetMapping
    public List<ApplicationSummary> findAll(@RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.findAll(user);
    }

    @GetMapping("/{id}")
    public ApplicationResponse find(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.find(id, user);
    }

    /** {@code If-None-Match: *} creates, {@code If-Match} with the revision changes. Nothing is overwritten unseen. */
    @PutMapping("/{id}")
    public ApplicationResponse save(@PathVariable String id, @Valid @RequestBody SaveApplicationRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String revision,
            @RequestHeader(name = HttpHeaders.IF_NONE_MATCH, required = false) String none,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.save(id, request.configuration(),
                revision == null ? null : revision.replace("\"", ""), "*".equals(none), user);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        runs.deleteApplication(id, user);
    }

    @PutMapping("/{id}/management-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveKey(@PathVariable String id, @Valid @RequestBody ManagementKeyRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        runs.saveKey(id, request.key(), user);
    }

    /** Only for administrators: allows load to the destination of this application. */
    @PutMapping("/{id}/target-approval")
    public ApplicationResponse approveTarget(@PathVariable String id, @Valid @RequestBody TargetApprovalRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.approveTarget(id, request.origin(), user);
    }

    @DeleteMapping("/{id}/target-approval")
    public ApplicationResponse revokeTarget(@PathVariable String id,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return applications.revokeTarget(id, user);
    }

    /** For the owner and administrators: who else has which role on the application and all its runs. */
    @GetMapping("/{id}/access")
    public ApplicationAccess access(@PathVariable String id, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.access(id, user);
    }

    /** Gives one or several registered participants a role. When one of them cannot get it, nobody does. */
    @PostMapping("/{id}/access")
    public ApplicationAccess grantAccess(@PathVariable String id, @Valid @RequestBody AccessRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.grantAccess(id, request.emails(), request.role(), user);
    }

    /** Gives one person a role, or changes it. */
    @PutMapping("/{id}/access/{email}")
    public ApplicationAccess grantAccess(@PathVariable String id, @PathVariable String email,
            @Valid @RequestBody RoleRequest request, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.grantAccess(id, List.of(email), request.role(), user);
    }

    /**
     * Ends the person's access to the application and all its reports, and excludes the person while it is shared with
     * all. Runs the person started go on and stay theirs to follow, stop and clean up.
     */
    @DeleteMapping("/{id}/access/{email}")
    public ApplicationAccess revokeAccess(@PathVariable String id, @PathVariable String email,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.revokeAccess(id, email, user);
    }

    /** Shares the application with every registered participant, also future ones, in one role. */
    @PutMapping("/{id}/access-all")
    public ApplicationAccess shareWithEveryone(@PathVariable String id, @Valid @RequestBody RoleRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.shareWithEveryone(id, request.role(), user);
    }

    @DeleteMapping("/{id}/access-all")
    public ApplicationAccess unshareWithEveryone(@PathVariable String id,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.unshareWithEveryone(id, user);
    }
}
