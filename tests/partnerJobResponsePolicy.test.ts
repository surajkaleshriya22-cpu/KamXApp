import test from 'node:test';
import assert from 'node:assert/strict';
import { getPartnerJobResponseConflict } from '../src/utils/partnerJobResponsePolicy';

const requestedBooking = { status: 'requested' };

test('eligible partner can accept an unclaimed requested job', () => {
  assert.equal(getPartnerJobResponseConflict(requestedBooking, 'partner-a'), null);
});

test('eligible partner can decline an unclaimed requested job', () => {
  assert.equal(getPartnerJobResponseConflict(requestedBooking, 'partner-a'), null);
});

test('declined job remains available to a different partner', () => {
  const declined = { ...requestedBooking, declinedPartnerUids: ['partner-a'] };
  assert.equal(getPartnerJobResponseConflict(declined, 'partner-b'), null);
  assert.equal(getPartnerJobResponseConflict(declined, 'partner-b'), null);
});

test('same partner cannot decline the same job twice', () => {
  const declined = { ...requestedBooking, declinedPartnerUids: ['partner-a'] };
  assert.equal(getPartnerJobResponseConflict(declined, 'partner-a'), 'BOOKING_ALREADY_DECLINED');
});

test('partner cannot accept a job after previously declining it', () => {
  const declined = { ...requestedBooking, declinedPartnerUids: ['partner-a'] };
  assert.equal(getPartnerJobResponseConflict(declined, 'partner-a'), 'BOOKING_ALREADY_DECLINED');
});

test('already assigned or claimed jobs cannot be accepted or declined', () => {
  const assigned = { status: 'assigned', technicianUid: 'partner-b', technicianId: 'partner-b' };
  assert.equal(getPartnerJobResponseConflict(assigned, 'partner-a'), 'BOOKING_ALREADY_CLAIMED');
  assert.equal(getPartnerJobResponseConflict(assigned, 'partner-a'), 'BOOKING_ALREADY_CLAIMED');
});

test('cancelled and completed jobs cannot be accepted or declined', () => {
  for (const status of ['cancelled', 'completed', 'in_progress']) {
    assert.equal(getPartnerJobResponseConflict({ status }, 'partner-a'), 'BOOKING_ALREADY_CLAIMED');
    assert.equal(getPartnerJobResponseConflict({ status }, 'partner-a'), 'BOOKING_ALREADY_CLAIMED');
  }
});
