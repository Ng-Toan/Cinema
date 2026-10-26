import {adminIndex,inDayRange} from './adminSelectors.js';
// Frontend-only proposal mapped to V1 + V2. No network or database writes.
export const DEMO_TODAY = '2026-10-26';
const moneyFormatter=new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND',maximumFractionDigits:0});
const compactFormatter=new Intl.NumberFormat('vi-VN',{notation:'compact',maximumFractionDigits:1});
const dayFormatter=new Intl.DateTimeFormat('vi-VN',{timeZone:'Asia/Ho_Chi_Minh'});
const timeFormatter=new Intl.DateTimeFormat('vi-VN',{hour:'2-digit',minute:'2-digit',timeZone:'Asia/Ho_Chi_Minh'});
export const money = n => moneyFormatter.format(n || 0);
export const compact = n => compactFormatter.format(n || 0);
export const dateVN = d => dayFormatter.format(new Date(d.length === 10 ? d+'T05:00:00Z' : d));
export const timeVN = d => timeFormatter.format(new Date(d));
export const addDays = (d,n) => new Date(Date.parse(d+'T05:00:00Z')+n*86400000).toISOString().slice(0,10);
export const localDay = utc => new Date(Date.parse(utc)+7*3600000).toISOString().slice(0,10);
export const uuid = n => `00000000-0000-4000-8000-${String(n).padStart(12,'0')}`;
export const label = {
 ACTIVE:'Hoạt động',INACTIVE:'Ngừng hoạt động',PUBLISHED:'Đã công bố',DRAFT:'Bản nháp',HIDDEN:'Đã ẩn',VISIBLE:'Hiển thị',DELETED:'Đã xóa',
 OPEN:'Đang mở',CLOSED:'Đã đóng',CANCELLED:'Đã hủy',CONFIRMED:'Đã xác nhận',PENDING_PAYMENT:'Chờ thanh toán',EXPIRED:'Hết hạn',
 SUCCEEDED:'Thành công',PENDING:'Chờ xử lý',UNKNOWN:'Cần đối soát',FAILED:'Thất bại',PROCESSING:'Đang xử lý',
 AVAILABLE:'Đang bán',LOCKED:'Đã khóa',PENDING_VERIFICATION:'Chờ xác minh',VALID:'Hợp lệ',VOID:'Vô hiệu',REVOKED:'Đã thu hồi',USED:'Đã sử dụng',
 VERIFIED:'Đã xác minh',SENDING:'Đang gửi',INVALIDATED:'Mất hiệu lực',CUSTOMER:'Khách hàng',ADMIN:'Quản trị viên',
 CUSTOMER_CANCEL:'Khách hủy đơn',LATE_PAYMENT:'Thanh toán muộn',EXCESS_PAYMENT:'Thanh toán dư',SOLD:'Đã bán',HELD:'Đang giữ',BLOCKED:'Đã chặn'
};
export const colors = ['#a1b8c9','#b2e5d0','#9c9cf2','#aedcf4','#1c1c1c','#c6c7f8'];
export function seed() {
 const genres = ['Khoa học viễn tưởng','Hành động','Tâm lý','Hoạt hình','Phiêu lưu','Gia đình'].map((name,i)=>({id:String(i+1),name}));
 const movies = [
  ['Dune: Hành tinh cát',155,'T13','dune.webp',['1','2','5']],['Interstellar',169,'T13','interstellar.webp',['1','3']],
  ['Inception',148,'T16','inception.webp',['1','2']],['Top Gun: Maverick',130,'T13','maverick.webp',['2','3']],
  ['Avengers: Endgame',181,'T13','endgame.webp',['2','5']],['Avatar',162,'T13','avatar.webp',['1','5']]
 ].map(([title,durationMinutes,ageRating,poster,genreIds],i)=>({id:String(9007199254740993n+BigInt(i)),title,durationMinutes,ageRating,posterUrl:'/homepage/assets/booking-wall/'+poster,genreIds,description:'Một câu chuyện điện ảnh giàu cảm xúc, đưa người xem vào hành trình khám phá những lựa chọn, thử thách và sự kết nối giữa con người.',status:i===5?'DRAFT':'PUBLISHED'}));
 const seatTypes = [{id:'1',name:'Thường'},{id:'2',name:'VIP'},{id:'3',name:'Đôi'}];
 const rooms = Array.from({length:4},(_,i)=>({id:String(i+1),name:'Phòng '+String(i+1).padStart(2,'0'),status:i===3?'INACTIVE':'ACTIVE'}));
 const seats = rooms.flatMap(r=>Array.from({length:80},(_,i)=>({id:String(Number(r.id)*1000+i),roomId:r.id,seatTypeId:i>=60?'3':i>=30?'2':'1',seatCode:String.fromCharCode(65+Math.floor(i/10))+String(i%10+1).padStart(2,'0'),rowLabel:String.fromCharCode(65+Math.floor(i/10)),seatNumber:i%10+1,status:'ACTIVE'})));
 const accounts = ['Nguyễn Minh Anh','Trần Hoàng Nam','Lê Thảo Nguyên','Phạm Gia Huy','Võ Bảo Châu','Đặng Khánh Linh','Ngô Tuấn Kiệt','Bùi Hà My','Đỗ Minh Quân','Vũ Thu Hà','Hoàng Anh Thư','Lý Đức Anh','Quản trị Cinema'].map((fullName,i)=>({id:String(i+1),fullName,email:`khach${i+1}@example.com`,phone:'090'+String(1234000+i),dateOfBirth:'1998-06-15',role:i===12?'ADMIN':'CUSTOMER',status:i===10?'LOCKED':i===11?'PENDING_VERIFICATION':'ACTIVE',emailVerified:i!==11,createdAt:`2026-10-${String(i+1).padStart(2,'0')}T03:00:00Z`}));
 const foods=[{id:'1',name:'Combo hai người',description:'Bắp caramel lớn và hai nước ngọt',currentPrice:125000,imageUrl:'/homepage/assets/combo-kernel-photo.webp',status:'AVAILABLE'},{id:'2',name:'Bắp caramel lớn',description:'Bắp rang vị caramel',currentPrice:65000,imageUrl:'/homepage/assets/combo-popcorn-slim.webp',status:'AVAILABLE'},{id:'3',name:'Nước ngọt',description:'Ly lớn 700 ml',currentPrice:35000,imageUrl:'/homepage/assets/combo-drink-photo.webp',status:'AVAILABLE'},{id:'4',name:'Combo một người',description:'Một bắp và một nước',currentPrice:85000,imageUrl:'/homepage/assets/combo-kernel-photo.webp',status:'INACTIVE'}];
 const showtimes=[], bookings=[],payments=[],refunds=[],tickets=[],refundAttempts=[];
 for(let day=-55;day<=6;day++) {
  const date=addDays(DEMO_TODAY,day);
  for(let room=0;room<3;room++) for(let slot=0;slot<4;slot++) {
   const m=movies[(room+slot+((day+56)%4))%4],hour=9+slot*3.5;
   const start=new Date(date+`T${String(Math.floor(hour)).padStart(2,'0')}:${hour%1?'30':'00'}:00+07:00`);
   const id=String(5000+((day+55)*12)+room*4+slot);
   showtimes.push({id,movieId:m.id,roomId:String(room+1),startAt:start.toISOString(),endAt:new Date(+start+m.durationMinutes*60000).toISOString(),cleanupMinutes:15,status:day<0?'CLOSED':'OPEN',prices:[{seatTypeId:'1',unitPrice:85000},{seatTypeId:'2',unitPrice:110000},{seatTypeId:'3',unitPrice:180000}]});
   if(day>0)continue;
   const orderCount=2+((day+55+room+slot)%4);
   for(let n=0;n<orderCount;n++) {
    const seq=bookings.length+1,idB=String(10000+seq),count=1+(seq%3),status=seq%11===0?'CANCELLED':seq%7===0?'EXPIRED':day===0&&seq%5===0?'PENDING_PAYMENT':'CONFIRMED';
    const food=seq%3!==0?[{foodProductId:foods[seq%3].id,productNameSnapshot:foods[seq%3].name,quantity:1,unitPriceSnapshot:foods[seq%3].currentPrice}]:[];
    const seatLines=Array.from({length:count},(_,j)=>({id:String(40000+seq*4+j),seatCodeSnapshot:String.fromCharCode(68+Math.floor((n*3+j)/10))+String((n*3+j)%10+1).padStart(2,'0'),seatTypeNameSnapshot:'VIP',unitPriceSnapshot:110000}));
    const createdAt=date+'T01:'+String(seq%60).padStart(2,'0')+':00Z',paid= status==='CONFIRMED'||status==='CANCELLED'||(status==='EXPIRED'&&seq%2===0);
    const b={id:idB,bookingCode:uuid(seq),accountId:String(1+seq%10),showtimeId:id,totalAmount:count*110000+food.reduce((s,f)=>s+f.quantity*f.unitPriceSnapshot,0),currency:'VND',status,holdGeneration:1,createdAt,holdExpiresAt:new Date(Math.min(Date.parse(createdAt)+5*60000,+start-15*60000)).toISOString(),seats:seatLines,food};
    bookings.push(b);
    if(status==='CONFIRMED'||status==='CANCELLED') seatLines.forEach((s,j)=>tickets.push({id:String(70000+seq*4+j),bookingSeatId:s.id,bookingId:idB,ticketCode:uuid(70000+seq*4+j),status:status==='CANCELLED'?'VOID':'VALID',issuedAt:createdAt,voidedAt:status==='CANCELLED'?createdAt:null,seatCode:s.seatCodeSnapshot}));
    const p={id:String(20000+seq),bookingId:idB,merchantReference:uuid(20000+seq),provider:'VNPAY',amount:b.totalAmount,currency:'VND',status:paid?'SUCCEEDED':status==='PENDING_PAYMENT'?'UNKNOWN':'FAILED',createdAt,succeededAt:paid?createdAt:null,lastCheckedAt:createdAt};payments.push(p);
    if(status==='CANCELLED'||(status==='EXPIRED'&&paid)) {
     const r={id:String(30000+seq),paymentAttemptId:p.id,refundCode:uuid(30000+seq),amount:p.amount,currency:'VND',reason:status==='CANCELLED'?'CUSTOMER_CANCEL':'LATE_PAYMENT',status:day===0?'PENDING':seq%3===0?'UNKNOWN':'SUCCEEDED',createdAt,succeededAt:day!==0&&seq%3!==0?createdAt:null};refunds.push(r);
     refundAttempts.push({id:String(80000+seq),refundId:r.id,attemptNumber:1,result:r.status==='SUCCEEDED'?'SUCCEEDED':'UNKNOWN',requestedAt:createdAt,responseCode:r.status==='SUCCEEDED'?'00':'TIMEOUT'});
    }
   }
  }
 }
 const news=[['Lịch chiếu tuần này: những cuộc phiêu lưu trên màn ảnh','PUBLISHED'],['Trải nghiệm điện ảnh, trọn vẹn từng khoảnh khắc','PUBLISHED'],['Thông tin ưu đãi cuối tuần','DRAFT'],['Thông báo bảo trì phòng chiếu','HIDDEN']].map(([title,status],i)=>({id:String(i+1),title,status,content:'Cập nhật thông tin mới nhất từ Cinema. Nội dung mẫu phục vụ duyệt giao diện quản trị.',imageUrl:'/homepage/assets/cinema-movie-time.jpg',publishedAt:status==='PUBLISHED'?'2026-10-25T02:00:00Z':''}));
 const reviews=Array.from({length:18},(_,i)=>({id:String(i+1),accountId:String(i%10+1),movieId:movies[i%4].id,rating:3+i%3,comment:['Hình ảnh và âm thanh rất ấn tượng. Một trải nghiệm đáng xem ở rạp.','Câu chuyện hấp dẫn, nhịp phim tốt và diễn xuất thuyết phục.','Phim khá hay, đoạn cuối để lại nhiều cảm xúc.'][i%3],status:i%5===0?'HIDDEN':'VISIBLE',moderationReason:i%5===0?'Nội dung chứa thông tin không liên quan':'',createdAt:addDays(DEMO_TODAY,-i-1)+'T03:00:00Z'}));
 const notifications=accounts.slice(0,8).map((a,i)=>({id:String(i+1),accountId:a.id,kind:i%2?'BOOKING_CONFIRMED':'REFUND_UPDATED',content:i%2?'Đặt vé thành công. Vé của bạn đã sẵn sàng.':'Yêu cầu hoàn tiền đã được cập nhật.',readAt:i%3?'2026-10-26T03:00:00Z':null,createdAt:new Date(Date.parse('2026-10-26T02:30:00Z')-i*45*60000).toISOString(),sourceEventId:uuid(900+i)}));
 const audit=[['Cập nhật phim','Movie',movies[0].title],['Điều chỉnh giá suất chiếu','Showtime','Phòng 01 · 19:30'],['Ẩn đánh giá','Review','Đánh giá #6'],['Công bố bài viết','NewsArticle',news[0].title]].map(([action,targetType,targetReference],i)=>({id:String(i+1),actorAccountId:'13',action,targetType,targetReference,reason:'Cập nhật nội dung vận hành',occurredAt:`2026-10-26T0${3-i}:12:00Z`,traceCode:'demo-'+(100+i)}));

 const sessions=accounts.slice(0,6).map((a,i)=>({id:String(i+1),accountId:a.id,status:i===3?'REVOKED':i===4?'USED':'ACTIVE',createdAt:'2026-10-25T02:00:00Z',expiresAt:'2026-11-01T02:00:00Z',revokeReason:i===3?'Người dùng đăng xuất':''}));
 const verification=accounts.slice(0,6).map((a,i)=>({id:uuid(1100+i),email:a.email,purpose:'REGISTER',status:['ACTIVE','VERIFIED','USED','FAILED','INVALIDATED','UNKNOWN'][i],failedAttempts:i%3,expiresAt:'2026-10-26T04:10:00Z',createdAt:'2026-10-26T04:00:00Z'}));
 const otpMetadata=accounts.slice(0,6).map((a,i)=>({id:String(1200+i),email:a.email,purpose:i%2?'RESET_PASSWORD':'VERIFY_EMAIL',status:['ACTIVE','EXPIRED','USED','INVALIDATED','EXPIRED','USED'][i],failedAttempts:i%3,expiresAt:'2026-10-26T04:10:00Z',createdAt:'2026-10-26T04:00:00Z'}));
 return {otpMetadata,genres,movies,seatTypes,rooms,seats,accounts,foods,showtimes,bookings,payments,refunds,tickets,refundAttempts,news,reviews,notifications,audit,sessions,verification};
}
const reportCache=new WeakMap();
export function report(db,from,to) {
 let cache=reportCache.get(db);if(!cache){cache=new Map();reportCache.set(db,cache);}const key=from+'|'+to;if(cache.has(key))return cache.get(key);
 const index=adminIndex(db);
 const bookings=inDayRange(index.bookingsByDay,from,to), confirmed=bookings.filter(b=>b.status==='CONFIRMED');
 const cash=inDayRange(index.successfulPaymentsByDay,from,to).reduce((s,p)=>s+p.amount,0);
 const refunded=inDayRange(index.successfulRefundsByDay,from,to).reduce((s,r)=>s+r.amount,0);
 const revenue=confirmed.reduce((s,b)=>s+b.totalAmount,0), ticketRevenue=confirmed.reduce((s,b)=>s+b.seats.reduce((n,t)=>n+t.unitPriceSnapshot,0),0);
 const shows=inDayRange(index.showsByDay,from,to).filter(s=>s.status!=='CANCELLED'&&s.status!=='DRAFT');
 const sold=shows.reduce((n,s)=>n+(index.soldByShowtime.get(s.id)||0),0);
 const capacity=shows.reduce((n,s)=>n+(index.activeCapacityByRoom.get(s.roomId)||0),0);
 const result={bookings,confirmed,revenue,ticketRevenue,foodRevenue:revenue-ticketRevenue,cash,refunded,net:cash-refunded,tickets:confirmed.reduce((s,b)=>s+b.seats.length,0),occupancy:capacity?sold/capacity*100:0,pendingRefund:inDayRange(index.refundsByDay,from,to).filter(r=>r.status!=='SUCCEEDED').reduce((s,r)=>s+r.amount,0)};
 cache.set(key,result);return result;
}
export function series(db,from,to) {
 const out=[];for(let d=from;d<=to;d=addDays(d,1)){const r=report(db,d,d);out.push({date:d,label:d.slice(8)+'/'+d.slice(5,7),revenue:r.revenue,tickets:r.tickets,food:r.foodRevenue,net:r.net,cash:r.cash,refunded:r.refunded});}return out;
}
export function validateShowtime(db,value,editingId) {
 const m=db.movies.find(m=>m.id===value.movieId),room=db.rooms.find(r=>r.id===value.roomId);
 if(!m||!room)return 'Chọn phim và phòng chiếu.';
 if(room.status!=='ACTIVE')return 'Phòng đang ngừng hoạt động. Hãy chọn phòng khác.';
 if(m.status!=='PUBLISHED')return 'Chỉ tạo suất cho phim đã công bố.';
 const start=Date.parse(value.startAt),end=start+m.durationMinutes*60000;
 if(!Number.isFinite(start))return 'Nhập ngày và giờ chiếu hợp lệ.';
 const locked=editingId&&db.bookings.some(b=>b.showtimeId===editingId&&(b.status==='CONFIRMED'||b.status==='PENDING_PAYMENT'));
 if(locked)return 'Suất đã có vé hoặc đang giữ ghế. Không được sửa phim, phòng, giờ và giá.';
 if(db.showtimes.some(s=>s.id!==editingId&&s.roomId===value.roomId&&s.status!=='CANCELLED'&&start<Date.parse(s.endAt)+15*60000&&end+15*60000>Date.parse(s.startAt)))return 'Lịch bị trùng trong phòng này, bao gồm 15 phút dọn phòng. Hãy chọn giờ khác.';
 if(value.prices.some(p=>!Number.isFinite(Number(p.unitPrice))||Number(p.unitPrice)<0))return 'Giá vé phải là số không âm.';
 return '';
}


