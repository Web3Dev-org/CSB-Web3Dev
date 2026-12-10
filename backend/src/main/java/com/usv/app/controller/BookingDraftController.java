
package com.usv.app.controller;

import com.usv.app.service.BookingDraftService;
import com.usv.app.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import ro.usv.sport.api.BookingDraftsApi;
import ro.usv.sport.dto.BookingDraft;
import ro.usv.sport.dto.CreateDraftRequest;
import ro.usv.sport.dto.UpdateDraftRequest;
import ro.usv.sport.dto.BookingDetail;
import ro.usv.sport.dto.BookingRequest;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class BookingDraftController implements BookingDraftsApi {

    private final BookingDraftService draftService;
    private final UserRepository userRepository;

    private Long getCurrentUserId() {
        Authentication auth =
                SecurityContextHolder.getContext().getAuthentication();

        if (auth == null || !auth.isAuthenticated()
                || "anonymousUser".equals(auth.getPrincipal())) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Autentificare necesara."
            );
        }

        return userRepository.findByEmail(auth.getName())
                .map(user -> user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Utilizator negasit."
                ));
    }

    private BookingDraft toDto(Map<String, Object> row) {
        BookingDraft draft = new BookingDraft();

        draft.setId(((Number) row.get("id")).longValue());
        draft.setFacilityId(
                ((Number) row.get("facilityId")).longValue()
        );
        draft.setFacilityName((String) row.get("facilityName"));
        draft.setCurrentStep(
                ((Number) row.get("currentStep")).intValue()
        );
        draft.setMaxStepReached(
                ((Number) row.get("maxStepReached")).intValue()
        );

        draft.setFormData(
                row.get("formData") != null
                        ? row.get("formData").toString()
                        : null
        );

        draft.setBookingId(
                row.get("bookingId") != null
                        ? ((Number) row.get("bookingId")).longValue()
                        : null
        );

        draft.setCreatedAt(row.get("createdAt").toString());
        draft.setUpdatedAt(row.get("updatedAt").toString());

        return draft;
    }

    @Override
    public ResponseEntity<List<BookingDraft>> listDrafts() {
        return ResponseEntity.ok(
                draftService.listDrafts(getCurrentUserId())
                        .stream()
                        .map(this::toDto)
                        .toList()
        );
    }

    @Override
    public ResponseEntity<BookingDraft> getDraft(Long id) {
        return ResponseEntity.ok(
                toDto(draftService.getDraft(getCurrentUserId(), id))
        );
    }

    @Override
    public ResponseEntity<BookingDraft> createDraft(
            CreateDraftRequest request) {

        if (request.getFacilityId() == null
                || request.getFacilityId() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Facilitate invalida."
            );
        }

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(toDto(draftService.createDraft(
                        getCurrentUserId(),
                        request.getFacilityId()
                )));
    }

    @Override
    public ResponseEntity<BookingDraft> updateDraft(
            Long id,
            UpdateDraftRequest request) {

        return ResponseEntity.ok(
                toDto(draftService.updateDraft(
                        getCurrentUserId(),
                        id,
                        request.getCurrentStep(),
                        request.getMaxStepReached(),
                        request.getFormData()
                ))
        );
    }

    @Override
    public ResponseEntity<Void> deleteDraft(Long id) {
        draftService.deleteDraft(getCurrentUserId(), id);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<BookingDetail> submitDraft(
            Long id,
            BookingRequest request) {

        return ResponseEntity.ok(
                draftService.submitDraft(
                        getCurrentUserId(),
                        id,
                        request
                )
        );
    }
}
