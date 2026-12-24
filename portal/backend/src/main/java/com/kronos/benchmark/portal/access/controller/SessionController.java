package com.kronos.benchmark.portal.access.controller;

import com.kronos.benchmark.portal.access.dto.SessionResponse;
import com.kronos.benchmark.portal.common.config.PortalProperties;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class SessionController {

    private final PortalProperties.AuthMode mode;

    SessionController(PortalProperties properties) {
        this.mode = properties.auth().mode();
    }

    /** Who is signed in, for the header of the page. */
    @GetMapping("/me")
    public SessionResponse me(@RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return new SessionResponse(user.email(), user.admin(), mode);
    }
}
