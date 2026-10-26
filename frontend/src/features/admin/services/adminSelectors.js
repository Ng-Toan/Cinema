// Build joins once per immutable snapshot. Never scan payments inside bookings.find.
const snapshots=new WeakMap();
const byId=items=>new Map(items.map(item=>[item.id,item]));
const groupBy=(items,key)=>{const map=new Map();for(const item of items){const id=typeof key==='function'?key(item):item[key];if(id==null)continue;const group=map.get(id);if(group)group.push(item);else map.set(id,[item]);}return map;};
const sumSeats=orders=>orders.reduce((n,b)=>n+b.seats.length,0);
const vietnamDay=utc=>utc?new Date(Date.parse(utc)+7*3600000).toISOString().slice(0,10):null;
export function inDayRange(groups,from,to){const result=[];for(const [day,items] of groups)if(day>=from&&day<=to)result.push(...items);return result;}
export function adminIndex(db){
 const cached=snapshots.get(db);if(cached)return cached;
 const index={accounts:byId(db.accounts),movies:byId(db.movies),rooms:byId(db.rooms),showtimes:byId(db.showtimes),bookings:byId(db.bookings),payments:byId(db.payments),refunds:byId(db.refunds)};
 index.bookingsByShowtime=groupBy(db.bookings,'showtimeId');
 index.bookingsByAccount=groupBy(db.bookings,'accountId');
 index.paymentsByBooking=groupBy(db.payments,'bookingId');
 index.refundsByBooking=groupBy(db.refunds,r=>index.payments.get(r.paymentAttemptId)?.bookingId);
 index.attemptsByRefund=groupBy(db.refundAttempts,'refundId');
 index.seatsByRoom=groupBy(db.seats,'roomId');
 index.activeCapacityByRoom=new Map(db.rooms.map(r=>[r.id,(index.seatsByRoom.get(r.id)||[]).filter(s=>s.status==='ACTIVE').length]));
 index.soldByShowtime=new Map([...index.bookingsByShowtime].map(([id,orders])=>[id,sumSeats(orders.filter(b=>b.status==='CONFIRMED'))]));
 index.bookingsByDay=groupBy(db.bookings,b=>vietnamDay(b.createdAt));
 index.showsByDay=groupBy(db.showtimes,s=>vietnamDay(s.startAt));
 index.successfulPaymentsByDay=groupBy(db.payments.filter(p=>p.status==='SUCCEEDED'),p=>vietnamDay(p.succeededAt));
 index.successfulRefundsByDay=groupBy(db.refunds.filter(r=>r.status==='SUCCEEDED'),r=>vietnamDay(r.succeededAt));
 index.refundsByDay=groupBy(db.refunds,r=>vietnamDay(r.createdAt));
 snapshots.set(db,index);return index;
}
const displayCode=value=>value?.slice(-8).toUpperCase()||'—';
const ledgerCache=new WeakMap();
export function transactionRows(db,entity){
 let cache=ledgerCache.get(db);if(!cache){cache=new Map();ledgerCache.set(db,cache);}if(cache.has(entity))return cache.get(entity);
 const index=adminIndex(db);
 const rows=[...db[entity]].reverse().map(x=>{
  const payment=entity==='refunds'?index.payments.get(x.paymentAttemptId):null;
  const booking=entity==='bookings'?x:index.bookings.get(payment?.bookingId||x.bookingId);
  const show=index.showtimes.get(booking?.showtimeId);
  return {...x,customer:index.accounts.get(booking?.accountId)?.fullName||'—',movie:index.movies.get(show?.movieId)?.title||'—',bookingRef:booking?.bookingCode,room:index.rooms.get(show?.roomId)?.name||'—',startAt:show?.startAt,displayCode:displayCode(entity==='bookings'?x.bookingCode:entity==='tickets'?x.ticketCode:entity==='payments'?x.merchantReference:x.refundCode)};
 });
 cache.set(entity,rows);return rows;
}
export function bookingForRecord(db,entity,record){
 const index=adminIndex(db);if(entity==='bookings')return record;
 if(entity==='refunds')return index.bookings.get(index.payments.get(record.paymentAttemptId)?.bookingId)||null;
 if(entity==='payments'||entity==='tickets')return index.bookings.get(record.bookingId)||null;
 return null;
}
