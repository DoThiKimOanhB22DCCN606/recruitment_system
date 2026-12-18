package com.rms.iam.controller;

import com.rms.iam.entity.Tenant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import com.rms.common.exception.RmsException;
import com.rms.common.exception.ErrorCode;
import org.springframework.security.access.prepost.PreAuthorize;
import com.rms.iam.service.TenantService;
import com.rms.iam.service.UserService;
import com.rms.iam.dto.request.CreateHrAdminRequest;
import com.rms.iam.dto.response.UserDto;
import com.rms.iam.entity.AuditLog;
import com.rms.iam.service.AuditLogService.NamedLog;
import com.rms.iam.service.AtsAuditLogClient.AtsAuditEntry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasAuthority('SYS_ADMIN')")
public class AdminController {

    private final TenantService tenantService;
    private final com.rms.iam.service.AuditLogService auditLogService;
    private final UserService userService;
    private final com.rms.iam.service.CompanyRegistrationService companyRegistrationService;
    private final com.rms.iam.service.AtsAuditLogClient atsAuditLogClient;

    public AdminController(TenantService tenantService,
                           com.rms.iam.service.AuditLogService auditLogService,
                           UserService userService,
                           com.rms.iam.service.CompanyRegistrationService companyRegistrationService,
                           com.rms.iam.service.AtsAuditLogClient atsAuditLogClient) {
        this.tenantService = tenantService;
        this.auditLogService = auditLogService;
        this.userService = userService;
        this.companyRegistrationService = companyRegistrationService;
        this.atsAuditLogClient = atsAuditLogClient;
    }

    @GetMapping("/company-registrations")
    public List<com.rms.iam.service.CompanyRegistrationService.PendingRegistration> pendingCompanyRegistrations() {
        return companyRegistrationService.pending();
    }

    @PostMapping("/company-registrations/{id}/approve")
    public Tenant approveCompanyRegistration(@PathVariable UUID id) {
        return companyRegistrationService.approve(id);
    }

    @PostMapping("/company-registrations/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rejectCompanyRegistration(@PathVariable UUID id, @Valid @RequestBody CompanyRejectionRequest request) {
        companyRegistrationService.reject(id, request.reason());
    }

    public record CompanyRejectionRequest(@NotBlank @Size(max = 1000) String reason) {}

    @PostMapping("/users/hr-admins")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDto createHrAdmin(@Valid @RequestBody CreateHrAdminRequest request) {
        return userService.createHrAdmin(request.getEmail(), request.getPassword(), request.getTenantId());
    }

    @GetMapping("/audit-logs")
    public Page<NamedLog<AuditLog>> getAuditLogs(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) String tenantName,
            @RequestParam(required = false) String actorName,
            @RequestParam(required = false) String entityName,
            @RequestParam(required = false) java.time.Instant from,
            @RequestParam(required = false) java.time.Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return auditLogService.searchNamedLogs(tenantId, actorId, entityId, actionType, from, to,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")), tenantName, actorName, entityName);
    }

    @GetMapping("/audit-logs/ats")
    public Page<NamedLog<AtsAuditEntry>> getAtsAuditLogs(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) String tenantName,
            @RequestParam(required = false) String actorName,
            @RequestParam(required = false) String entityName,
            @RequestParam(required = false) java.time.Instant from,
            @RequestParam(required = false) java.time.Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return atsAuditLogClient.search(tenantId, actorId, entityId, actionType, from, to, page, size,
                tenantName, actorName, entityName);
    }

    @GetMapping("/tenants")
    public List<Tenant> getAllTenants() {
        return tenantService.getAllTenants();
    }

    @GetMapping("/tenants/{id}")
    public Tenant getTenant(@PathVariable UUID id) {
        return tenantService.getTenant(id);
    }
    
    @PostMapping("/tenants")
    @ResponseStatus(HttpStatus.CREATED)
    public Tenant createTenant(@Valid @RequestBody Tenant tenant) {
        return tenantService.createTenant(tenant);
    }

    @PutMapping("/tenants/{id}")
    public Tenant updateTenant(@PathVariable UUID id, @Valid @RequestBody Tenant tenant) {
        return tenantService.updateTenant(id, tenant);
    }

    @DeleteMapping("/tenants/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTenant(@PathVariable UUID id) {
        tenantService.deleteTenant(id);
    }

    @PatchMapping("/tenants/{id}/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void suspendTenant(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID actorId) {
        tenantService.suspendTenant(id, actorId);
    }

    @PatchMapping("/tenants/{id}/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void activateTenant(@PathVariable UUID id) {
        tenantService.activateTenant(id);
    }
}
