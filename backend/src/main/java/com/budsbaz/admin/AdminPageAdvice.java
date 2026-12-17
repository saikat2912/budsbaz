package com.budsbaz.admin;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Values every admin page template can use. */
@ControllerAdvice(basePackageClasses = AdminPageAdvice.class)
class AdminPageAdvice {

    @ModelAttribute("adminName")
    String adminName(Authentication auth) {
        return auth == null ? null : auth.getName();
    }
}
