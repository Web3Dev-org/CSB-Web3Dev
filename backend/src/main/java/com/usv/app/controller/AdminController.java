package com.usv.app.controller;

import com.usv.app.service.AdminCalendarService;
import com.usv.app.service.AdminFacilityService;
import com.usv.app.service.AdminSettingsService;
import com.usv.app.service.AdminStatsService;
import com.usv.app.service.AdminUserService;
import com.usv.app.service.AuditService;
import com.usv.app.service.BookingService;
import com.usv.app.service.FacilityBlockService;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import ro.usv.sport.api.AdminApi;
import ro.usv.sport.dto.AdminBookingDetail;
import ro.usv.sport.dto.AdminBookingRequest;
import ro.usv.sport.dto.AdminCalendarDay;
import ro.usv.sport.dto.AdminCreatedUser;
import ro.usv.sport.dto.AdminStats;
import ro.usv.sport.dto.AdminUser;
import ro.usv.sport.dto.AppSettings;
import ro.usv.sport.dto.AppSettingsPatch;
import ro.usv.sport.dto.AuditLogPage;
import ro.usv.sport.dto.CreateTermsRequest;
import ro.usv.sport.dto.Equipment;
import ro.usv.sport.dto.EquipmentPatch;
import ro.usv.sport.dto.EquipmentRequest;
import ro.usv.sport.dto.TermsVersion;
import ro.usv.sport.dto.AdminUserDetail;
import ro.usv.sport.dto.AdminUserPage;
import ro.usv.sport.dto.BookingDetail;
import ro.usv.sport.dto.CreateUserRequest;
import ro.usv.sport.dto.PasswordResetResult;
import ro.usv.sport.dto.UpdateAdminUserRequest;
import ro.usv.sport.dto.VerifyStatusRequest;
import ro.usv.sport.dto.BookingStatus;
import ro.usv.sport.dto.CancelBookingRequest;
import ro.usv.sport.dto.Facility;
import ro.usv.sport.dto.FacilityBlock;
import ro.usv.sport.dto.FacilityBlockRequest;
import ro.usv.sport.dto.FacilityHours;
import ro.usv.sport.dto.FacilityPatch;
import ro.usv.sport.dto.FacilityRequest;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class AdminController implements AdminApi {

    private final BookingService bookingService;
    private final FacilityBlockService facilityBlockService;
    private final AdminFacilityService adminFacilityService;
    private final AdminUserService adminUserService;
    private final AdminStatsService adminStatsService;
    private final AdminCalendarService adminCalendarService;
    private final AdminSettingsService adminSettingsService;
    private final AuditService auditService;

    @Override
    public ResponseEntity<List<AdminBookingRequest>> listAdminBookings(BookingStatus status) {
        return ResponseEntity.ok(bookingService.listAdminBookings(status));
    }

    @Override
    public ResponseEntity<BookingDetail> approveBooking(Long id) {
        return ResponseEntity.ok(bookingService.approveBooking(id));
    }

    @Override
    public ResponseEntity<BookingDetail> rejectBooking(
            Long id,
            CancelBookingRequest cancelBookingRequest) {
        String reason = cancelBookingRequest != null ? cancelBookingRequest.getReason() : null;
        return ResponseEntity.ok(bookingService.rejectBooking(id, reason));
    }

    @Override
    public ResponseEntity<FacilityBlock> createFacilityBlock(FacilityBlockRequest facilityBlockRequest) {
        return ResponseEntity.status(201).body(facilityBlockService.create(facilityBlockRequest));
    }

    @Override
    public ResponseEntity<List<FacilityBlock>> listFacilityBlocks(Long facilityId) {
        return ResponseEntity.ok(facilityBlockService.list(facilityId));
    }

    @Override
    public ResponseEntity<Void> deleteFacilityBlock(Long id) {
        facilityBlockService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<List<Facility>> listAdminFacilities(Boolean includeInactive) {
        return ResponseEntity.ok(adminFacilityService.list(!Boolean.FALSE.equals(includeInactive)));
    }

    @Override
    public ResponseEntity<Facility> createFacility(FacilityRequest facilityRequest) {
        return ResponseEntity.status(201).body(adminFacilityService.create(facilityRequest));
    }

    @Override
    public ResponseEntity<Facility> getAdminFacility(Long id) {
        return ResponseEntity.ok(adminFacilityService.get(id));
    }

    @Override
    public ResponseEntity<Facility> updateFacility(Long id, FacilityPatch facilityPatch) {
        return ResponseEntity.ok(adminFacilityService.update(id, facilityPatch));
    }

    @Override
    public ResponseEntity<Void> deleteFacility(Long id) {
        adminFacilityService.deactivate(id);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Facility> replaceFacilityHours(Long id, List<FacilityHours> facilityHours) {
        return ResponseEntity.ok(adminFacilityService.replaceHours(id, facilityHours));
    }

    @Override
    public ResponseEntity<AdminUserPage> listAdminUsers(String q, String status, Boolean verified,
                                                        String role, Boolean active, Integer page, Integer size) {
        return ResponseEntity.ok(adminUserService.list(q, status, verified, role, active, page, size));
    }

    @Override
    public ResponseEntity<AdminUserDetail> getAdminUser(Long id) {
        return ResponseEntity.ok(adminUserService.getDetail(id));
    }

    @Override
    public ResponseEntity<AdminCreatedUser> createAdminUser(CreateUserRequest createUserRequest) {
        return ResponseEntity.status(201).body(adminUserService.createUser(createUserRequest));
    }

    @Override
    public ResponseEntity<AdminUserDetail> updateAdminUser(Long id, UpdateAdminUserRequest updateAdminUserRequest) {
        return ResponseEntity.ok(adminUserService.updateUser(id, updateAdminUserRequest));
    }

    @Override
    public ResponseEntity<AdminUserDetail> verifyUserStatus(Long id, VerifyStatusRequest verifyStatusRequest) {
        return ResponseEntity.ok(adminUserService.verifyStatus(id, verifyStatusRequest));
    }

    @Override
    public ResponseEntity<AdminUserDetail> unverifyUserStatus(Long id) {
        return ResponseEntity.ok(adminUserService.unverifyStatus(id));
    }

    @Override
    public ResponseEntity<PasswordResetResult> resetUserPassword(Long id) {
        return ResponseEntity.ok(adminUserService.resetPassword(id));
    }

    @Override
    public ResponseEntity<AdminUserDetail> deactivateUser(Long id) {
        return ResponseEntity.ok(adminUserService.deactivate(id));
    }

    @Override
    public ResponseEntity<AdminUserDetail> reactivateUser(Long id) {
        return ResponseEntity.ok(adminUserService.reactivate(id));
    }

    @Override
    public ResponseEntity<List<AdminUser>> listAdmins() {
        return ResponseEntity.ok(adminUserService.listAdmins());
    }

    @Override
    public ResponseEntity<AdminUserDetail> promoteUserToAdmin(Long id) {
        return ResponseEntity.ok(adminUserService.promote(id));
    }

    @Override
    public ResponseEntity<AdminUserDetail> demoteAdmin(Long id) {
        return ResponseEntity.ok(adminUserService.demote(id));
    }

    @Override
    public ResponseEntity<AdminStats> getAdminStats() {
        return ResponseEntity.ok(adminStatsService.getStats());
    }

    @Override
    public ResponseEntity<List<AdminCalendarDay>> getAdminCalendar(Long facilityId, LocalDate from, LocalDate to) {
        return ResponseEntity.ok(adminCalendarService.getCalendar(facilityId, from, to));
    }

    @Override
    public ResponseEntity<AdminBookingDetail> getAdminBooking(Long id) {
        return ResponseEntity.ok(bookingService.getAdminBookingById(id));
    }

    @Override
    public ResponseEntity<BookingDetail> cancelAdminBooking(Long id, CancelBookingRequest cancelBookingRequest) {
        String reason = cancelBookingRequest != null ? cancelBookingRequest.getReason() : null;
        return ResponseEntity.ok(bookingService.cancelBookingByAdmin(id, reason));
    }

    @Override
    public ResponseEntity<AppSettings> updateAppSettings(AppSettingsPatch appSettingsPatch) {
        return ResponseEntity.ok(adminSettingsService.updateSettings(appSettingsPatch));
    }

    @Override
    public ResponseEntity<List<TermsVersion>> listTermsVersions() {
        return ResponseEntity.ok(adminSettingsService.listTermsVersions());
    }

    @Override
    public ResponseEntity<TermsVersion> publishTermsVersion(CreateTermsRequest createTermsRequest) {
        return ResponseEntity.status(201).body(adminSettingsService.publishTerms(createTermsRequest));
    }

    @Override
    public ResponseEntity<List<Equipment>> listAdminEquipment(Boolean includeInactive) {
        return ResponseEntity.ok(adminSettingsService.listEquipment(!Boolean.FALSE.equals(includeInactive)));
    }

    @Override
    public ResponseEntity<Equipment> createEquipment(EquipmentRequest equipmentRequest) {
        return ResponseEntity.status(201).body(adminSettingsService.createEquipment(equipmentRequest));
    }

    @Override
    public ResponseEntity<Equipment> updateEquipment(Long id, EquipmentPatch equipmentPatch) {
        return ResponseEntity.ok(adminSettingsService.updateEquipment(id, equipmentPatch));
    }

    @Override
    public ResponseEntity<Void> deleteEquipment(Long id) {
        adminSettingsService.deactivateEquipment(id);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<AuditLogPage> listAuditLog(Long actorId, String entity, Integer page, Integer size) {
        return ResponseEntity.ok(auditService.list(actorId, entity, page, size));
    }
}