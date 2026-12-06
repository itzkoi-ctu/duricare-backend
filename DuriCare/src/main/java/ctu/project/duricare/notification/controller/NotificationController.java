package ctu.project.duricare.notification.controller;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.notification.dto.NotificationDtos.IntentState;
import ctu.project.duricare.notification.dto.NotificationDtos.LinkCreated;
import ctu.project.duricare.notification.dto.NotificationDtos.SubscriptionView;
import ctu.project.duricare.notification.dto.NotificationDtos.Subscriptions;
import ctu.project.duricare.notification.dto.NotificationDtos.TelegramState;
import ctu.project.duricare.notification.dto.NotificationInput;
import ctu.project.duricare.notification.service.INotificationService;

@RestController
@RequestMapping("/api/notifications")
@PreAuthorize("hasAnyRole('ADMIN','OWNER')")
public class NotificationController {
    private final INotificationService service;

    public NotificationController(INotificationService service) {
        this.service = service;
    }

    @ModelAttribute
    public void noStore(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/telegram")
    public TelegramState state() {
        return service.state();
    }

    @PostMapping("/telegram/link-intents")
    @ResponseStatus(HttpStatus.CREATED)
    public LinkCreated link(@RequestBody byte[] body) {
        NotificationInput.exact(body);
        return service.createLink();
    }

    @GetMapping("/telegram/link-intents/{id}")
    public IntentState intent(@PathVariable String id) {
        return service.intent(NotificationInput.uuid(id));
    }

    @PostMapping("/telegram/link-intents/{id}/confirm")
    public TelegramState confirm(@PathVariable String id, @RequestBody byte[] body) {
        var request = NotificationInput.exact(body, "expectedVersion", "expectedBindingVersion");
        return service.confirm(NotificationInput.uuid(id), NotificationInput.version(request.get("expectedVersion")),
                NotificationInput.version(request.get("expectedBindingVersion")));
    }

    @PostMapping("/telegram/disconnect")
    public TelegramState disconnect(@RequestBody byte[] body) {
        var request = NotificationInput.exact(body, "expectedBindingVersion");
        return service.disconnect(NotificationInput.version(request.get("expectedBindingVersion")));
    }

    @GetMapping("/subscriptions")
    public Subscriptions subscriptions(@RequestParam(required = false) String farmId,
            @RequestParam(defaultValue = "0") String afterZoneId, @RequestParam(defaultValue = "20") int limit) {
        return service.subscriptions(farmId == null ? null : NotificationInput.decimal(farmId, false),
                NotificationInput.decimal(afterZoneId, true), limit);
    }

    @PutMapping("/zones/{zoneId}/subscription")
    public SubscriptionView subscribe(@PathVariable String zoneId, @RequestBody byte[] body) {
        var request = NotificationInput.exact(body, "expectedVersion", "hardAlerts", "agenticAlerts");
        return service.subscribe(NotificationInput.decimal(zoneId, false),
                NotificationInput.version(request.get("expectedVersion")),
                NotificationInput.bool(request.get("hardAlerts")),
                NotificationInput.bool(request.get("agenticAlerts")));
    }
}
