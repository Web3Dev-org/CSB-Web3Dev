
package com.usv.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import java.sql.Statement;
import ro.usv.sport.dto.BookingDetail;
import ro.usv.sport.dto.BookingRequest;
import java.util.UUID;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class BookingDraftService {

    private final JdbcTemplate jdbcTemplate;
    private final BookingService bookingService;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listDrafts(Long userId) {
        return jdbcTemplate.queryForList(
            """
            SELECT d.id,
                   d.facility_id AS facilityId,
                   f.name AS facilityName,
                   d.current_step AS currentStep,
                   d.max_step_reached AS maxStepReached,
                   d.form_data AS formData,
                   d.booking_id AS bookingId,
                   d.created_at AS createdAt,
                   d.updated_at AS updatedAt

            FROM booking_drafts d
            JOIN facilities f ON f.id = d.facility_id
            LEFT JOIN bookings b ON b.id = d.booking_id
            WHERE d.user_id = ?
            AND (
                d.booking_id IS NULL
                OR b.status IN ('in_asteptare', 'aprobata')
            )
            AND NOT EXISTS (
                SELECT 1
                FROM payments p
                WHERE p.booking_id = d.booking_id
                AND (
                    p.status = 'reusita'
                    OR (
                        p.method = 'numerar'
                        AND p.status = 'initiata'
                    )
                )
            )
            ORDER BY d.updated_at DESC
            """,
            userId
        );
    }


    @Transactional
    public void deleteDraft(Long userId, Long draftId) {

        Map<String, Object> initialDraft = jdbcTemplate.queryForList(
                """
                SELECT booking_id
                FROM booking_drafts
                WHERE id = ? AND user_id = ?
                """,
                draftId, userId
        ).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Rezervarea nefinalizata nu exista."
                )
        );

        Object initialBookingId = initialDraft.get("booking_id");

        if (initialBookingId != null) {
            jdbcTemplate.queryForList(
                    "SELECT id FROM bookings WHERE id = ? FOR UPDATE",
                    ((Number) initialBookingId).longValue()
            );
        }

        Map<String, Object> draft = jdbcTemplate.queryForList(
                """
                SELECT booking_id
                FROM booking_drafts
                WHERE id = ? AND user_id = ?
                FOR UPDATE
                """,
                draftId, userId
        ).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Rezervarea nefinalizata nu mai exista."
                )
        );

        Object bookingId = draft.get("booking_id");

        if (!java.util.Objects.equals(initialBookingId, bookingId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Rezervarea a fost modificata. Incearca din nou."
            );
        }

        if (bookingId != null) {

            Long id = ((Number) bookingId).longValue();

            bookingService.cancelMyBooking(
                    id,
                    "Stergerea rezervarii nefinalizate"
            );
        }

        jdbcTemplate.update(
                """
                DELETE FROM booking_drafts
                WHERE id = ? AND user_id = ?
                """,
                draftId, userId
        );
    }



    @Transactional
    public Map<String, Object> createDraft(
            Long userId,
            Long facilityId) {

        Integer count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM facilities WHERE id = ? AND is_active = TRUE",
            Integer.class,
            facilityId
        );

        if (count == null || count == 0) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Facilitatea nu exista."
            );
        }

        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            var ps = connection.prepareStatement(
                """
                INSERT INTO booking_drafts
                    (user_id, facility_id, current_step, max_step_reached)
                VALUES (?, ?, 1, 1)
                """,
                Statement.RETURN_GENERATED_KEYS
            );

            ps.setLong(1, userId);
            ps.setLong(2, facilityId);

            return ps;
        }, keyHolder);

        Number key = keyHolder.getKey();

        if (key == null) {
            throw new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Rezervarea nefinalizata nu a putut fi creata."
            );
        }

        return getDraft(userId, key.longValue());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getDraft(
            Long userId,
            Long draftId) {

        return jdbcTemplate.queryForList(
            """
            SELECT d.id,
                   d.facility_id AS facilityId,
                   f.name AS facilityName,
                   d.current_step AS currentStep,
                   d.max_step_reached AS maxStepReached,
                   d.form_data AS formData,
                   d.booking_id AS bookingId,
                   d.created_at AS createdAt,
                   d.updated_at AS updatedAt
            FROM booking_drafts d
            JOIN facilities f ON f.id = d.facility_id
            WHERE d.id = ? AND d.user_id = ?
            """,
            draftId,
            userId
        ).stream().findFirst().orElseThrow(() ->
            new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Rezervarea nefinalizata nu a fost gasita."
            )
        );
    }

    @Transactional
    public Map<String, Object> updateDraft(
            Long userId,
            Long draftId,
            int currentStep,
            int maxStepReached,
            String formData) {

        if (currentStep < 1 || currentStep > 3
                || maxStepReached < currentStep
                || maxStepReached > 3) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Pasul rezervarii este invalid."
            );
        }

        int updated = jdbcTemplate.update(
            """
            UPDATE booking_drafts
            SET current_step = ?,
                max_step_reached = ?,
                form_data = ?,
                updated_at = CURRENT_TIMESTAMP
            WHERE id = ?
              AND user_id = ?
              AND booking_id IS NULL
            """,
            currentStep,
            maxStepReached,
            formData,
            draftId,
            userId
        );

        if (updated == 0) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Rezervarea nefinalizata nu poate fi actualizata."
            );
        }

        return getDraft(userId, draftId);
    }


    @Transactional
    public BookingDetail submitDraft(
            Long userId,
            Long draftId,
            BookingRequest request) {

        Map<String, Object> draft = jdbcTemplate.queryForList(
                """
                SELECT facility_id, booking_id
                FROM booking_drafts
                WHERE id = ? AND user_id = ?
                FOR UPDATE
                """,
                draftId,
                userId
        ).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Rezervarea nefinalizata nu exista."
                )
        );

        Object existingBookingId = draft.get("booking_id");

        if (existingBookingId != null) {
            return bookingService.getMyBookingById(
                    ((Number) existingBookingId).longValue()
            );
        }

        long facilityId =
                ((Number) draft.get("facility_id")).longValue();

        if (request.getFacilityId() == null ||
                request.getFacilityId().longValue() != facilityId) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Facilitatea nu corespunde rezervarii nefinalizate."
            );
        }

        BookingDetail booking = bookingService.createBooking(
                request,
                UUID.randomUUID()
        );

        jdbcTemplate.update(
                """
                UPDATE booking_drafts
                SET booking_id = ?,
                    current_step = 4,
                    max_step_reached = 4
                WHERE id = ? AND user_id = ?
                """,
                booking.getId(),
                draftId,
                userId
        );

        return booking;
    }

}