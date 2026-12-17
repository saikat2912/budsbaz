package com.budsbaz.admin;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.budsbaz.admin.AdminUsers.AdminUser;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/** Admin sign-in step 2: authenticator code, or first-time enrolment of an authenticator app. */
@Controller
class AdminAuthController {

    static final String PENDING_SECRET = "pendingTotpSecret";
    static final String ATTEMPTS = "totpAttempts";
    static final int MAX_ATTEMPTS = 5;

    private final AdminUsers users;
    private final TotpSecretCipher cipher;
    private final AuditLog audit;
    private final SecurityContextRepository contextRepository;
    private final Clock clock;

    AdminAuthController(AdminUsers users, TotpSecretCipher cipher, AuditLog audit,
                        SecurityContextRepository adminSecurityContextRepository, Clock clock) {
        this.users = users;
        this.cipher = cipher;
        this.audit = audit;
        this.contextRepository = adminSecurityContextRepository;
        this.clock = clock;
    }

    @GetMapping("/admin/login")
    String login() {
        return "admin/login";
    }

    @GetMapping("/admin/totp")
    String totpForm(Authentication auth) {
        AdminUser admin = current(auth);
        return admin.totpSecretEncrypted() == null ? "redirect:/admin/totp/enrol" : "admin/totp";
    }

    @PostMapping("/admin/totp")
    String verify(@RequestParam String code, Authentication auth, HttpServletRequest request, HttpServletResponse response) {
        AdminUser admin = current(auth);
        if (admin.totpSecretEncrypted() == null) {
            return "redirect:/admin/totp/enrol";
        }
        if (attemptsExhausted(request.getSession())) {
            return lockOut(admin, request);
        }
        if (!Totp.verify(cipher.decrypt(admin.totpSecretEncrypted()), code, clock.instant())) {
            audit.record(admin.id(), "ADMIN_TOTP_FAILED", "admin_user", admin.id().toString(), null, Map.of());
            return "redirect:/admin/totp?error";
        }
        completeSignIn(auth, request, response);
        audit.record(admin.id(), "ADMIN_SIGNED_IN", "admin_user", admin.id().toString(), null, Map.of());
        return "redirect:/admin";
    }

    @GetMapping("/admin/totp/enrol")
    String enrolForm(Authentication auth, HttpSession session, Model model) {
        AdminUser admin = current(auth);
        if (admin.totpSecretEncrypted() != null) {
            return "redirect:/admin/totp";
        }
        String secret = (String) session.getAttribute(PENDING_SECRET);
        if (secret == null) {
            secret = Totp.newSecret();
            session.setAttribute(PENDING_SECRET, secret);
        }
        model.addAttribute("secret", secret.replaceAll("(.{4})(?!$)", "$1 "));
        model.addAttribute("otpauthUri", Totp.otpauthUri("budsbaz admin", admin.username(), secret));
        return "admin/totp-enrol";
    }

    @PostMapping("/admin/totp/enrol")
    String enrol(@RequestParam String code, Authentication auth, HttpServletRequest request, HttpServletResponse response) {
        AdminUser admin = current(auth);
        if (admin.totpSecretEncrypted() != null) {
            return "redirect:/admin/totp";
        }
        HttpSession session = request.getSession();
        String secret = (String) session.getAttribute(PENDING_SECRET);
        if (secret == null) {
            return "redirect:/admin/totp/enrol";
        }
        if (attemptsExhausted(session)) {
            return lockOut(admin, request);
        }
        if (!Totp.verify(secret, code, clock.instant())) {
            return "redirect:/admin/totp/enrol?error";
        }
        users.saveTotpSecret(admin.id(), cipher.encrypt(secret));
        session.removeAttribute(PENDING_SECRET);
        audit.record(admin.id(), "ADMIN_TOTP_ENROLLED", "admin_user", admin.id().toString(), null, Map.of());
        completeSignIn(auth, request, response);
        audit.record(admin.id(), "ADMIN_SIGNED_IN", "admin_user", admin.id().toString(), null, Map.of());
        return "redirect:/admin";
    }

    private AdminUser current(Authentication auth) {
        return users.byUsername(auth.getName()).orElseThrow(() -> new IllegalStateException("Admin account disappeared"));
    }

    /** Counts this attempt; true once more than {@link #MAX_ATTEMPTS} have been made in this session. */
    private static boolean attemptsExhausted(HttpSession session) {
        Integer attempts = (Integer) session.getAttribute(ATTEMPTS);
        int next = attempts == null ? 1 : attempts + 1;
        session.setAttribute(ATTEMPTS, next);
        return next > MAX_ATTEMPTS;
    }

    private String lockOut(AdminUser admin, HttpServletRequest request) {
        audit.record(admin.id(), "ADMIN_TOTP_LOCKED_OUT", "admin_user", admin.id().toString(), null, Map.of());
        request.getSession().invalidate();
        SecurityContextHolder.clearContext();
        return "redirect:/admin/login?locked";
    }

    private void completeSignIn(Authentication passwordStep, HttpServletRequest request, HttpServletResponse response) {
        request.changeSessionId();
        UsernamePasswordAuthenticationToken full = UsernamePasswordAuthenticationToken.authenticated(
                passwordStep.getPrincipal(), null, List.of(new SimpleGrantedAuthority(AdminUsers.ADMIN_ROLE)));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(full);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        request.getSession().removeAttribute(ATTEMPTS);
    }
}
