import test from 'node:test';
import assert from 'node:assert/strict';
import { getPartnerJobResponseConflict } from '../src/utils/partnerJobResponsePolicy';

const requestedBooking = { status: 'requested' };

test('eligible partner can accept an unclaimed requested job', () => {
  assert.equal(getPartnerJobResponseConflict('accept', requestedBooking, 'partner-a'), null);
});

test('eligible partner can decline an unclaimed requested job', () => {
  assert.equal(getPartnerJobResponseConflict('reject', requestedBooking, 'partner-a'), null);
});

test('declined job remains available to a different partner', () => {
  const declined = { ...requestedBooking, declinedPartnerUids: ['partner-a'] };
  assert.equal(getPartnerJobResponseConflict('reject', declined, 'partner-b'), null);
  assert.equal(getPartnerJobResponseConflict('accept', declined, 'partner-b'), null);
});

test('same partner cannot decline the same job twice', () => {
  const declined = { ...requestedBooking, declinedPartnerUids: ['partner-a'] };
  assert.equal(getPartnerJobResponseConflict('reject', declined, 'partner-a'), 'BOOKING_ALREADY_DECLINED');
});

test('partner cannot accept a job after previously declining it', () => {
  const declined = { ...requestedBooking, declinedPartnerUids: ['partner-a'] };
  assert.equal(getPartnerJobResponseConflict('accept', declined, 'partner-a'), 'BOOKING_ALREADY_DECLINED');
});

test('already assigned or claimed jobs cannot be accepted or declined', () => {
  const assigned = { status: 'assigned', technicianUid: 'partner-b', technicianId: 'partner-b' };
  assert.equal(getPartnerJobResponseConflict('accept', assigned, 'partner-a'), 'BOOKING_ALREADY_CLAIMED');
  assert.equal(getPartnerJobResponseConflict('reject', assigned, 'partner-a'), 'BOOKING_ALREADY_CLAIMED');
});

test('cancelled and completed jobs cannot be accepted or declined', () => {
  for (const status of ['cancelled', 'completed', 'in_progress']) {
    assert.equal(getPartnerJobResponseConflict('accept', { status }, 'partner-a'), 'BOOKING_ALREADY_CLAIMED');
    assert.equal(getPartnerJobResponseConflict('reject', { status }, 'partner-a'), 'BOOKING_ALREADY_CLAIMED');
  }
});
