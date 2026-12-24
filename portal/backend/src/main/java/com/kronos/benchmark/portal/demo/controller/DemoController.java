package com.kronos.benchmark.portal.demo.controller;

import com.kronos.benchmark.portal.application.dto.ApplicationResponse;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import com.kronos.benchmark.portal.demo.dto.DemoResponse;
import com.kronos.benchmark.portal.demo.model.DemoMode;
import com.kronos.benchmark.portal.demo.service.DemoService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/demo")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class DemoController {

    private final DemoService demo;

    @GetMapping
    public DemoResponse find() {
        return DemoResponse.of(demo.isAvailable());
    }

    /** Creates the demo application of a mode, or returns the one that exists. Nothing is started. */
    @PostMapping
    public ApplicationResponse open(@RequestParam(defaultValue = "SYNCHRONOUS") DemoMode mode,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return demo.open(mode, user);
    }
}
