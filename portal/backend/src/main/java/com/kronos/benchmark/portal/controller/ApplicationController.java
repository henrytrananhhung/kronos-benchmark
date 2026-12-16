package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.dto.request.ManagementKeyRequest;
import com.kronos.benchmark.portal.dto.request.SaveApplicationRequest;
import com.kronos.benchmark.portal.dto.response.ApplicationResponse;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary;
import com.kronos.benchmark.portal.service.ApplicationService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/applications")
class ApplicationController {

    private final ApplicationService applications;

    ApplicationController(ApplicationService applications) {
        this.applications = applications;
    }

    @GetMapping
    List<ApplicationSummary> findAll() {
        return applications.findAll();
    }

    @GetMapping("/{id}")
    ApplicationResponse find(@PathVariable String id) {
        return applications.find(id);
    }

    @PutMapping("/{id}")
    ApplicationResponse save(@PathVariable String id, @Valid @RequestBody SaveApplicationRequest request) {
        return applications.save(id, request.configuration());
    }

    @PutMapping("/{id}/management-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveKey(@PathVariable String id, @Valid @RequestBody ManagementKeyRequest request) {
        applications.saveKey(id, request.key());
    }
}
