package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.config.PortalProperties;
import com.kronos.benchmark.portal.dto.access.SessionResponse;
import com.kronos.benchmark.portal.security.CurrentUser;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class SessionController {

    private final PortalProperties properties;

    /** Who is signed in, for the header of the page. */
    @GetMapping("/me")
    public SessionResponse me(@RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return new SessionResponse(user.email(), user.admin(), properties.auth().mode());
    }
}
