
CREATE TABLE IF NOT EXISTS booking_drafts (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNSIGNED NOT NULL,
    facility_id BIGINT UNSIGNED NOT NULL,
    current_step INT NOT NULL DEFAULT 1,
    max_step_reached INT NOT NULL DEFAULT 1,
    form_data JSON NULL,
    booking_id BIGINT UNSIGNED NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_draft_user
        FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE,

    CONSTRAINT fk_draft_facility
        FOREIGN KEY (facility_id)
        REFERENCES facilities(id) ON DELETE CASCADE,

    CONSTRAINT fk_draft_booking
        FOREIGN KEY (booking_id)
        REFERENCES bookings(id) ON DELETE CASCADE,

    CONSTRAINT chk_draft_step
        CHECK (current_step BETWEEN 1 AND 4),

    CONSTRAINT chk_draft_max_step
        CHECK (max_step_reached BETWEEN current_step AND 4),

    UNIQUE KEY ux_draft_booking (booking_id),
    INDEX ix_drafts_user (user_id, updated_at)
) ENGINE=InnoDB;
