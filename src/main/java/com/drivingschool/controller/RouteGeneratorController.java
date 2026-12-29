package com.drivingschool.controller;

import com.drivingschool.model.AppUser;
import com.drivingschool.model.PracticeRoute;
import com.drivingschool.repository.AppUserRepository;
import com.drivingschool.service.RouteGeneratorService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/**
 * Shared controller serving the Interactive Bucharest Route Generator
 * for both Trainees (/trainee/routes) and Instructors (/instructor/routes).
 */
@Controller
public class RouteGeneratorController {

    private final RouteGeneratorService routeService;
    private final AppUserRepository appUserRepository;

    public RouteGeneratorController(RouteGeneratorService routeService, AppUserRepository appUserRepository) {
        this.routeService = routeService;
        this.appUserRepository = appUserRepository;
    }

    @GetMapping("/trainee/routes")
    public String traineeRoutes(@RequestParam(required = false) Integer selectedId,
                                Authentication authentication,
                                Model model) {
        return renderRoutePage(selectedId, authentication, model, "TRAINEE", "/trainee");
    }

    @GetMapping("/instructor/routes")
    public String instructorRoutes(@RequestParam(required = false) Integer selectedId,
                                   Authentication authentication,
                                   Model model) {
        return renderRoutePage(selectedId, authentication, model, "INSTRUCTOR", "/instructor");
    }

    @PostMapping("/trainee/routes/generate")
    public String generateTraineeRoute(@RequestParam String startZone,
                                       @RequestParam String difficulty,
                                       @RequestParam(defaultValue = "60") int durationMinutes,
                                       @RequestParam(required = false) List<String> focusSkills,
                                       Authentication authentication,
                                       RedirectAttributes redirectAttributes) {
        return handleGenerate(startZone, difficulty, durationMinutes, focusSkills, false,
                authentication, "TRAINEE", "/trainee/routes", redirectAttributes);
    }

    @PostMapping("/instructor/routes/generate")
    public String generateInstructorRoute(@RequestParam String startZone,
                                          @RequestParam String difficulty,
                                          @RequestParam(defaultValue = "60") int durationMinutes,
                                          @RequestParam(required = false) List<String> focusSkills,
                                          @RequestParam(defaultValue = "true") boolean recommended,
                                          Authentication authentication,
                                          RedirectAttributes redirectAttributes) {
        return handleGenerate(startZone, difficulty, durationMinutes, focusSkills, recommended,
                authentication, "INSTRUCTOR", "/instructor/routes", redirectAttributes);
    }

    @PostMapping("/trainee/routes/{id}/delete")
    public String deleteTraineeRoute(@PathVariable Integer id,
                                     Authentication authentication,
                                     RedirectAttributes redirectAttributes) {
        return handleDelete(id, authentication, "TRAINEE", "/trainee/routes", redirectAttributes);
    }

    @PostMapping("/instructor/routes/{id}/delete")
    public String deleteInstructorRoute(@PathVariable Integer id,
                                        Authentication authentication,
                                        RedirectAttributes redirectAttributes) {
        return handleDelete(id, authentication, "INSTRUCTOR", "/instructor/routes", redirectAttributes);
    }

    private String renderRoutePage(Integer selectedId,
                                   Authentication authentication,
                                   Model model,
                                   String role,
                                   String basePath) {
        AppUser user = appUserRepository.findByUsername(authentication.getName());
        Integer userId = user != null ? user.getUserId() : null;
        boolean isInstructor = "INSTRUCTOR".equals(role);

        List<PracticeRoute> routes = routeService.getRoutesForUser(userId, isInstructor);

        PracticeRoute activeRoute = null;
        if (selectedId != null) {
            activeRoute = routes.stream()
                    .filter(r -> selectedId.equals(r.getRouteId()))
                    .findFirst()
                    .orElse(null);
        }
        if (activeRoute == null && !routes.isEmpty()) {
            activeRoute = routes.getFirst();
        }

        model.addAttribute("role", role);
        model.addAttribute("basePath", basePath);
        model.addAttribute("currentUserId", userId);
        model.addAttribute("zones", routeService.getBucharestZones());
        model.addAttribute("skills", routeService.getAvailableSkills());
        model.addAttribute("routes", routes);
        model.addAttribute("activeRoute", activeRoute);
        model.addAttribute("username", authentication.getName());

        return "routes/route-generator";
    }

    private String handleGenerate(String startZone,
                                  String difficulty,
                                  int durationMinutes,
                                  List<String> focusSkills,
                                  boolean recommended,
                                  Authentication authentication,
                                  String role,
                                  String redirectBase,
                                  RedirectAttributes redirectAttributes) {
        AppUser user = appUserRepository.findByUsername(authentication.getName());
        Integer userId = user != null ? user.getUserId() : null;

        try {
            PracticeRoute created = routeService.generateAndSaveBucharestRoute(
                    startZone, difficulty, durationMinutes, focusSkills, role, userId, recommended);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Generated new Bucharest route: " + created.getRouteName());
            return "redirect:" + redirectBase + "?selectedId=" + created.getRouteId();
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", "Could not generate route: " + e.getMessage());
            return "redirect:" + redirectBase;
        }
    }

    private String handleDelete(Integer id,
                                Authentication authentication,
                                String role,
                                String redirectBase,
                                RedirectAttributes redirectAttributes) {
        AppUser user = appUserRepository.findByUsername(authentication.getName());
        Integer userId = user != null ? user.getUserId() : null;

        try {
            routeService.deleteRoute(id, userId, role);
            redirectAttributes.addFlashAttribute("successMessage", "Route deleted.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:" + redirectBase;
    }
}
