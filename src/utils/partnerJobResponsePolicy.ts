export type PartnerJobResponseAction = 'accept' | 'reject';

export interface PartnerJobResponseBookingState {
  status?: unknown;
  technicianUid?: unknown;
  technicianId?: unknown;
  declinedPartnerUids?: unknown;
}

/**
 * Enforce one-way job responses consistently for both API routes.
 * A partner who declined a job cannot later accept it through a direct API call.
 */
export function getPartnerJobResponseConflict(
  action: PartnerJobResponseAction,
  booking: PartnerJobResponseBookingState,
  partnerUid: string
): 'BOOKING_ALREADY_CLAIMED' | 'BOOKING_ALREADY_DECLINED' | null {
  if (booking.status !== 'requested' || booking.technicianUid || booking.technicianId) {
    return 'BOOKING_ALREADY_CLAIMED';
  }
  const declinedBy = Array.isArray(booking.declinedPartnerUids)
    ? booking.declinedPartnerUids
    : [];
  if (declinedBy.includes(partnerUid)) return 'BOOKING_ALREADY_DECLINED';
  return null;
}
