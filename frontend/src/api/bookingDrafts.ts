
import { apiClient, unwrap } from "./client";

import type { components } from "./schema";

import type {
  BookingDetail,
  BookingRequest,
} from "./index";

import type {
  BookingOptionsData,
} from "../components/booking/Options";

export type BookingDraft =
  components["schemas"]["BookingDraft"];

export function listBookingDrafts(): Promise<BookingDraft[]> {
  return unwrap(
    apiClient.GET("/booking-drafts"),
  );
}

export function getBookingDraft(
  id: number,
): Promise<BookingDraft> {
  return unwrap(
    apiClient.GET("/booking-drafts/{id}", {
      params: {
        path: { id },
      },
    }),
  );
}

export function createBookingDraft(
  facilityId: number,
): Promise<BookingDraft> {
  return unwrap(
    apiClient.POST("/booking-drafts", {
      body: { facilityId },
    }),
  );
}

export function updateBookingDraft(
  id: number,
  currentStep: number,
  maxStepReached: number,
  optionsData: BookingOptionsData | null,
): Promise<BookingDraft> {
  return unwrap(
    apiClient.PUT("/booking-drafts/{id}", {
      params: {
        path: { id },
      },
      body: {
        currentStep,
        maxStepReached,
        formData: JSON.stringify(optionsData),
      },
    }),
  );
}

export async function deleteBookingDraft(
  id: number,
): Promise<void> {
  await unwrap(
    apiClient.DELETE("/booking-drafts/{id}", {
      params: {
        path: { id },
      },
    }),
  );
}

export function submitBookingDraft(
  id: number,
  request: BookingRequest,
): Promise<BookingDetail> {
  return unwrap(
    apiClient.POST("/booking-drafts/{id}/submit", {
      params: {
        path: { id },
      },
      body: request,
    }),
  );
}