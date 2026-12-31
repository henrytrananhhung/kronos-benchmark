package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.portal.dto.run.StartCondition;
import com.kronos.benchmark.portal.dto.run.StartCondition.Kind;
import com.kronos.benchmark.portal.dto.run.StartCondition.State;
import com.kronos.benchmark.portal.dto.run.StartCondition.Who;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.security.CurrentUser;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Turns the checks of a start into conditions for the page, so that both always say the same. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class StartChecks {

    /** Runs a check of the start. What it refuses becomes the condition, with the same words. */
    public static StartCondition of(Kind kind, State refused, Who who, Runnable check) {
        try {
            check.run();
            return StartCondition.ready(kind);
        } catch (PortalException e) {
            return new StartCondition(kind, refused, e.issues().isEmpty() ? List.of(e.getMessage())
                    : e.issues().stream().map(ValidationIssue::message).distinct().toList(), who);
        }
    }

    /** Who changes the setup of an application. */
    public static Who manager(String owner, CurrentUser user) {
        return user.manages(owner) ? Who.YOU : Who.OWNER;
    }

    public static Who administrator(CurrentUser user) {
        return user.admin() ? Who.YOU : Who.ADMINISTRATOR;
    }
}
