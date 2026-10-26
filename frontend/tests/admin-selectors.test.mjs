import test from 'node:test';import assert from 'node:assert/strict';
import {seed,report,DEMO_TODAY,addDays,money,dateVN,timeVN} from '../src/features/admin/services/mockAdminData.js';
import {adminIndex,transactionRows,bookingForRecord} from '../src/features/admin/services/adminSelectors.js';
const db=seed();
test('refund joins preserve exact payment/booking/customer/movie IDs for every record',()=>{
 const rows=transactionRows(db,'refunds');assert.equal(rows.length,db.refunds.length);
 for(const row of rows){const source=db.refunds.find(r=>r.id===row.id),payment=db.payments.find(p=>p.id===source.paymentAttemptId),booking=db.bookings.find(b=>b.id===payment.bookingId),show=db.showtimes.find(s=>s.id===booking.showtimeId);assert.equal(row.amount,source.amount);assert.equal(row.bookingRef,booking.bookingCode);assert.equal(row.customer,db.accounts.find(a=>a.id===booking.accountId).fullName);assert.equal(row.movie,db.movies.find(m=>m.id===show.movieId).title);assert.equal(bookingForRecord(db,'refunds',source),booking);}
});
test('ledger and index reuse one snapshot and invalidate after an immutable edit or deletion',()=>{
 assert.equal(transactionRows(db,'refunds'),transactionRows(db,'refunds'));assert.equal(adminIndex(db),adminIndex(db));
 const account=db.accounts[0],changed={...db,accounts:db.accounts.map(a=>a.id===account.id?{...a,fullName:'Tên cập nhật'}:a)};
 assert.notEqual(adminIndex(changed),adminIndex(db));assert.ok(transactionRows(changed,'refunds').some(r=>r.customer==='Tên cập nhật'));assert.ok(!transactionRows(db,'refunds').some(r=>r.customer==='Tên cập nhật'));
 const deleted={...db,refunds:db.refunds.slice(1)};assert.equal(transactionRows(deleted,'refunds').length,db.refunds.length-1);
});
test('linked payment/refund/attempt groups are complete, without mixing bookings',()=>{
 const ix=adminIndex(db);for(const b of db.bookings){const expected=db.payments.filter(p=>p.bookingId===b.id);assert.deepEqual(ix.paymentsByBooking.get(b.id)||[],expected);const refunds=db.refunds.filter(r=>expected.some(p=>p.id===r.paymentAttemptId));assert.deepEqual(ix.refundsByBooking.get(b.id)||[],refunds);}for(const r of db.refunds)assert.deepEqual(ix.attemptsByRefund.get(r.id)||[],db.refundAttempts.filter(a=>a.refundId===r.id));
});
test('cached occupancy uses actual room capacities and confirmed seat counts',()=>{
 const from=addDays(DEMO_TODAY,-6),r=report(db,from,DEMO_TODAY),ix=adminIndex(db);for(const room of db.rooms)assert.equal(ix.activeCapacityByRoom.get(room.id),db.seats.filter(s=>s.roomId===room.id&&s.status==='ACTIVE').length);assert.ok(r.occupancy>=0&&r.occupancy<=100);
});
test('orphan metadata does not crash the proposed ledger view',()=>{
 const bad={...db,refunds:[{id:'9007199254740999',paymentAttemptId:'missing',amount:1000,status:'UNKNOWN'}]};const rows=transactionRows(bad,'refunds');assert.equal(rows[0].customer,'—');assert.equal(rows[0].id,'9007199254740999');assert.equal(bookingForRecord(bad,'refunds',rows[0]),null);
});
test('optimized reports retain the previously reviewed KPI values',()=>{
 const r=report(db,'2026-10-20','2026-10-26');assert.equal(r.revenue,56430000);assert.equal(r.tickets,446);assert.equal(r.refunded,8370000);assert.equal(r.confirmed.length,223);assert.equal(r.occupancy,446/6720*100);assert.equal(report(db,'2026-10-20','2026-10-26'),r);
});
test('day index respects Vietnam midnight and a changed immutable snapshot',()=>{
 const source=db.bookings[0];const changed={...db,bookings:[{...source,status:'CONFIRMED',createdAt:'2026-10-25T17:00:00Z'}],payments:[],refunds:[]};assert.equal(report(changed,'2026-10-26','2026-10-26').revenue,source.totalAmount);assert.equal(report(changed,'2026-10-25','2026-10-25').revenue,0);
 const updated={...changed,bookings:[{...changed.bookings[0],status:'CANCELLED'}]};assert.equal(report(updated,'2026-10-26','2026-10-26').revenue,0);
});
test('reused Intl formatters preserve money and Vietnam date/time output',()=>{
 for(const n of [0,85000,56430000])assert.equal(money(n),new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND',maximumFractionDigits:0}).format(n));
 for(const d of ['2026-10-25T17:00:00Z','2026-10-26T16:59:59Z']){assert.equal(dateVN(d),new Date(d).toLocaleDateString('vi-VN',{timeZone:'Asia/Ho_Chi_Minh'}));assert.equal(timeVN(d),new Date(d).toLocaleTimeString('vi-VN',{hour:'2-digit',minute:'2-digit',timeZone:'Asia/Ho_Chi_Minh'}));}
});
