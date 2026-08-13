package com.marina.labs.controller.web;

import com.marina.labs.model.entity.User;
import com.marina.labs.model.dto.request.RegisterRequest;
import com.marina.labs.repository.UserRepository;
import com.marina.labs.security.CustomUserDetails;
import com.marina.labs.security.SessionEstablisher;
import com.marina.labs.service.AuthService;
import com.marina.labs.service.AuthTokenService;
import com.marina.labs.service.RateLimitService;
import com.marina.labs.utils.ClientIpUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Slf4j
@Controller
@RequiredArgsConstructor
public class WebAuthController {

    private final AuthService authService;
    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final RateLimitService rateLimitService;
    private final AuthTokenService authTokenService;
    private final SessionEstablisher sessionEstablisher;

    @GetMapping("/login")
    public String loginPage() {
        return "login";
    }

    @PostMapping("/login")
    public String login(@RequestParam("login") String usernameOrEmail, @RequestParam String password,
                         @RequestParam(required = false) boolean rememberMe,
                         HttpServletRequest request, HttpServletResponse response,
                         RedirectAttributes redirectAttributes) {
        String ipAddress = ClientIpUtil.getClientIpAddress(request);

        try {
            rateLimitService.checkLoginAllowed(usernameOrEmail, ipAddress);

            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(usernameOrEmail, password));

            User user = ((CustomUserDetails) authentication.getPrincipal()).getUser();

            sessionEstablisher.establish(user, request, response);

            HttpSession session = request.getSession(false);
            if (rememberMe) {
                session.setMaxInactiveInterval(30 * 24 * 60 * 60); // 30 days
                authTokenService.issueRememberMeTokens(user, request, response);
            } else {
                session.setMaxInactiveInterval(60 * 60); // 1 hour
            }

            rateLimitService.recordLoginSuccess(usernameOrEmail);
            authService.recordSuccessfulLogin(user);

            return "redirect:/dashboard";

        } catch (DisabledException e) {
            String email = userRepository.findByEmailOrUsername(usernameOrEmail, usernameOrEmail)
                    .map(User::getEmail)
                    .orElse(usernameOrEmail);
            log.info("Login blocked - email not verified: {}", email);
            redirectAttributes.addFlashAttribute("info", "Please verify your email before signing in. We've sent you a code.");
            redirectAttributes.addAttribute("email", email);
            return "redirect:/verify-email";

        } catch (BadCredentialsException e) {
            rateLimitService.recordLoginFailure(usernameOrEmail, ipAddress);
            log.warn("Login failed for: {}", usernameOrEmail);
            redirectAttributes.addFlashAttribute("error", "Invalid username/email or password");
            redirectAttributes.addFlashAttribute("login", usernameOrEmail);
            return "redirect:/login";

        } catch (IllegalStateException e) {
            log.warn("Login blocked for: {} - {}", usernameOrEmail, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            redirectAttributes.addFlashAttribute("login", usernameOrEmail);
            return "redirect:/login";

        } catch (Exception e) {
            log.error("Login error", e);
            redirectAttributes.addFlashAttribute("error", "Login failed. Please try again.");
            redirectAttributes.addFlashAttribute("login", usernameOrEmail);
            return "redirect:/login";
        }
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        model.addAttribute("registerRequest", new RegisterRequest());
        return "register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("registerRequest") RegisterRequest request, BindingResult bindingResult,
                            HttpServletRequest httpRequest, RedirectAttributes redirectAttributes, Model model) {

        if (bindingResult.hasErrors()) {
            model.addAttribute("error", "Please correct the errors below");
            return "register";
        }

        String ipAddress = ClientIpUtil.getClientIpAddress(httpRequest);

        try {
            rateLimitService.checkRegisterAllowed(ipAddress);
            rateLimitService.recordRegisterAttempt(ipAddress);

            authService.register(request);

            log.info("User registered, verification email sent: {}", request.getEmail());

            redirectAttributes.addAttribute("email", request.getEmail());
            return "redirect:/verify-email";

        } catch (IllegalArgumentException | IllegalStateException e) {
            log.warn("Registration failed: {}", e.getMessage());
            model.addAttribute("error", e.getMessage());
            return "register";

        } catch (Exception e) {
            log.error("Registration error", e);
            model.addAttribute("error", "Registration failed. Please try again.");
            return "register";
        }
    }

    @GetMapping("/verify-email")
    public String verifyEmailPage(@RequestParam(required = false) String email, Model model) {
        model.addAttribute("email", email);
        return "verify-email";
    }

    @PostMapping("/verify-email")
    public String verifyEmail(@RequestParam String email, @RequestParam String code,
                               HttpServletRequest request, HttpServletResponse response,
                               RedirectAttributes redirectAttributes) {
        try {
            rateLimitService.checkVerifyEmailAllowed(email);

            User user = authService.verifyEmail(email, code, ClientIpUtil.getClientIpAddress(request));
            rateLimitService.recordVerifyEmailSuccess(email);

            sessionEstablisher.establish(user, request, response);

            log.info("Email verified and user logged in: {}", user.getEmail());

            redirectAttributes.addFlashAttribute("welcome", true);
            return "redirect:/dashboard";

        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            redirectAttributes.addAttribute("email", email);
            return "redirect:/verify-email";

        } catch (Exception e) {
            log.error("Email verification error", e);
            redirectAttributes.addFlashAttribute("error", "Something went wrong. Please try again.");
            redirectAttributes.addAttribute("email", email);
            return "redirect:/verify-email";
        }
    }

    @PostMapping("/verify-email/resend")
    public String resendVerification(@RequestParam String email, RedirectAttributes redirectAttributes) {
        try {
            authService.resendVerificationEmail(email);
            redirectAttributes.addFlashAttribute("success", "A new code has been sent to " + email);

        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());

        } catch (Exception e) {
            log.error("Resend verification error", e);
            redirectAttributes.addFlashAttribute("error", "Something went wrong. Please try again.");
        }

        redirectAttributes.addAttribute("email", email);
        return "redirect:/verify-email";
    }

    @GetMapping("/forgot-password")
    public String forgotPasswordPage() {
        return "forgot-password";
    }

    @PostMapping("/forgot-password")
    public String forgotPassword(@RequestParam String email, HttpServletRequest request, RedirectAttributes redirectAttributes) {
        String ipAddress = ClientIpUtil.getClientIpAddress(request);
        try {
            rateLimitService.checkPasswordResetRequestAllowed(ipAddress);
            rateLimitService.recordPasswordResetRequest(ipAddress);

            authService.requestPasswordReset(email);
            redirectAttributes.addFlashAttribute("success",
                    "If an account exists with this email, you will receive password reset instructions.");

        } catch (IllegalStateException e) {
            log.warn("Password reset request blocked: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());

        } catch (Exception e) {
            log.error("Password reset request error", e);
            redirectAttributes.addFlashAttribute("error", "Something went wrong. Please try again.");
        }
        return "redirect:/forgot-password";
    }

    @GetMapping("/reset-password")
    public String resetPasswordPage(@RequestParam(required = false) String token, Model model) {
        model.addAttribute("token", token);
        return "reset-password";
    }

    @PostMapping("/reset-password")
    public String resetPassword(@RequestParam String token, @RequestParam String newPassword,
                                 @RequestParam String confirmPassword, RedirectAttributes redirectAttributes) {
        try {
            authService.resetPassword(token, newPassword, confirmPassword);
            redirectAttributes.addFlashAttribute("success", "Your password has been reset. You can now sign in.");
            return "redirect:/login";

        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            redirectAttributes.addAttribute("token", token);
            return "redirect:/reset-password";

        } catch (Exception e) {
            log.error("Password reset error", e);
            redirectAttributes.addFlashAttribute("error", "Something went wrong. Please try again.");
            redirectAttributes.addAttribute("token", token);
            return "redirect:/reset-password";
        }
    }
}
