package com.ngtoan.cinema.application.reporting;
import com.ngtoan.cinema.application.auth.*;import com.ngtoan.cinema.application.movies.Movies;import com.ngtoan.cinema.application.payment.PaymentGateway;import com.ngtoan.cinema.domain.enums.*;
import java.time.*;import java.math.BigDecimal;import java.util.*;
import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(readOnly=true,timeout=30) public class Reports {
    private final ReportStore store;private final AuthStore auth;private final Clock clock;private final PaymentGateway gateway;
    public Reports(ReportStore store,AuthStore auth,Clock clock,PaymentGateway gateway){this.store=store;this.auth=auth;this.clock=clock;this.gateway=gateway;}
    public record Cash(List<Map<String,Object>> rows,Map<String,BigDecimal> totals){}
    public record Groups(List<Map<String,Object>> items,long total,Map<String,BigDecimal> totals){}
    public record TicketActivity(List<Map<String,Object>> rows,Map<String,Long> totals){}
    public record Result(ReportStore.Range range,Instant asOf,String consistency,Cash cash,Groups movies,Groups foods,ReportStore.Shows shows,Map<String,Object> operations,boolean automaticProcessingEnabled,TicketActivity ticketActivity){}
    public record Overview(LocalDate today,Instant asOf,Cash week,Map<String,Object> operations,ReportStore.Shows shows,List<Map<String,Object>> bookings,List<Map<String,Object>> reviews,boolean automaticProcessingEnabled,TicketActivity ticketActivity){}
    private static final List<String> ACTIVITY_COLUMNS = List.of("period", "confirmedOrders", "issuedTickets", "issuedPlaces", "cancelledOrders", "voidedTickets", "voidedPlaces");
    private static final List<String> ACTIVITY_LABELS = List.of("Kỳ sự kiện (giờ Việt Nam)", "Đơn xác nhận", "Vé phát hành", "Chỗ đã cấp vé", "Đơn hủy", "Vé vô hiệu do hủy", "Chỗ vô hiệu do hủy");
    private void admin(Movies.Actor actor){if(actor==null)throw new AuthFailure(401);auth.lockFamily(actor.family());var a=auth.account(actor.id(),false);var s=auth.active(actor.family(),actor.id());if(a==null||a.getStatus()!=AccountStatus.ACTIVE||!a.isEmailVerified()||s==null||!s.getExpiresAt().isAfter(LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC)))throw new AuthFailure(401);if(a.getRole()!=AccountRole.ADMIN)throw new Movies.Failure(403,"forbidden","Chỉ Admin được đọc báo cáo.");}
    private ReportStore.Range range(LocalDate from,LocalDate to,String grain,Long movie,Long room){
        LocalDate today=LocalDate.now(clock.withZone(ZoneId.of("Asia/Ho_Chi_Minh")));if(from==null)from=today.minusDays(6);if(to==null)to=today;
        if(from.getYear()<2||to.getYear()>9998||to.isBefore(from)||java.time.temporal.ChronoUnit.DAYS.between(from,to)>365||!Set.of("day","month").contains(grain)||movie!=null&&movie<=0||room!=null&&room<=0)throw new Movies.Failure(400,"report_range","Chọn khoảng ngày hợp lệ, tối đa 366 ngày.");
        return new ReportStore.Range(from,to,grain,movie,room,clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
    }
    private static BigDecimal amount(Object value){return value==null?BigDecimal.ZERO:new BigDecimal(value.toString());}
    private Cash cash(ReportStore.Range r){var raw=store.cash(r);var grouped=new TreeMap<String,Map<String,Object>>();
        for(LocalDate d=r.from();!d.isAfter(r.to());d=d.plusDays(1)){String key=r.grain().equals("month")?d.toString().substring(0,7):d.toString();grouped.computeIfAbsent(key,k->{var row=new LinkedHashMap<String,Object>();row.put("period",k);for(String f:List.of("collected","refunded","net","ticketSales","foodSales","otherReceipts","orderRefunds","otherRefunds","receipts"))row.put(f,BigDecimal.ZERO);return row;});}
        for(var item:raw){var row=grouped.get(item.get("period").toString());for(String f:List.of("collected","refunded","ticketSales","foodSales","otherReceipts","orderRefunds","otherRefunds","receipts"))row.put(f,amount(row.get(f)).add(amount(item.get(f))));}
        var total=new LinkedHashMap<String,BigDecimal>();for(var row:grouped.values()){row.put("net",amount(row.get("collected")).subtract(amount(row.get("refunded"))));row.forEach((k,v)->{if(v instanceof BigDecimal n)total.merge(k,n,BigDecimal::add);});}return new Cash(List.copyOf(grouped.values()),total);
    }
    private Groups groups(List<Map<String,Object>> rows,int page,int size){var totals=new LinkedHashMap<String,BigDecimal>();for(var row:rows)for(String key:List.of("orders","tickets","places","ticketAmount","voidTickets","quantity","amount","cancelledQuantity","cancelledAmount"))if(row.containsKey(key))totals.merge(key,amount(row.get(key)),BigDecimal::add);return new Groups(rows.stream().skip((long)page*size).limit(size).toList(),rows.size(),totals);}
    private TicketActivity ticketActivity(ReportStore.Range range) {
        var rows = store.ticketActivity(range);
        var totals = new LinkedHashMap<String,Long>();
        for (String key : ACTIVITY_COLUMNS.subList(1, ACTIVITY_COLUMNS.size())) {
            totals.put(key, rows.stream().mapToLong(row -> ((Number) row.get(key)).longValue()).sum());
        }
        return new TicketActivity(rows, totals);
    }
    public Result report(Movies.Actor actor,LocalDate from,LocalDate to,String grain,Long movie,Long room,int page,int size){admin(actor);page(page,size);var r=range(from,to,grain,movie,room);return new Result(r,r.asOf(),"READ_COMMITTED; sự kiện tiền, đơn và vé dùng cùng cutoff, trạng thái vận hành là hiện tại khi đọc",cash(r),groups(store.movies(r),page,size),groups(store.foods(r),page,size),store.shows(r,"all",page,size),store.operations(r),gateway.automaticProcessingEnabled(),ticketActivity(r));}
    public Overview overview(Movies.Actor actor,String scope,int page){admin(actor);page(page,10);if(!Set.of("active","history","all").contains(scope))throw new Movies.Failure(400,"report_scope","Nhóm suất không hợp lệ.");LocalDate day=LocalDate.now(clock.withZone(ZoneId.of("Asia/Ho_Chi_Minh")));var r=range(day,day,"day",null,null);var week=new ReportStore.Range(day.minusDays(6),day,"day",null,null,r.asOf());return new Overview(day,r.asOf(),cash(week),store.operations(r),store.shows(r,scope,page,10),store.latestBookings(r),store.latestReviews(),gateway.automaticProcessingEnabled(),ticketActivity(r));}
    public ReportStore.Entries entries(Movies.Actor actor,LocalDate from,LocalDate to,String type,String status,int page,int size){admin(actor);page(page,size);if(!Set.of("payments","refunds").contains(type))throw new Movies.Failure(400,"report_kind","Loại giao dịch không hợp lệ.");if(!Set.of("","PENDING","PROCESSING","UNKNOWN","FAILED").contains(status))throw new Movies.Failure(400,"report_state","Trạng thái không hợp lệ.");return store.entries(range(from,to,"day",null,null),type,status,page,size);}
    public Map<String,Object> options(Movies.Actor actor){admin(actor);return store.options();}
    private static void page(int page,int size){if(page<0||page>1000000||size<1||size>50)throw new Movies.Failure(400,"report_page","Trang hoặc kích thước trang không hợp lệ.");}
    public byte[] export(Movies.Actor actor,LocalDate from,LocalDate to,String grain,Long movie,Long room,String tab,String view){admin(actor);var r=range(from,to,grain,movie,room);if(!Set.of("cash","movies","foods").contains(tab)||!Set.of("sales","shows").contains(view))throw new Movies.Failure(400,"report_export","Tab/góc nhìn không hợp lệ.");
        List<Map<String,Object>> rows;List<String> columns,labels;
        Object cancelledShows = null;
        if(tab.equals("cash")){rows=cash(r).rows();columns=List.of("period","collected","refunded","net","receipts","ticketSales","foodSales","otherReceipts","orderRefunds","otherRefunds");labels=List.of("Kỳ","Tổng thu VND","Hoàn thành công VND","Thu ròng VND","Giao dịch thu","Vé thuộc đơn hợp lệ VND","Món thuộc đơn hợp lệ VND","Khoản thu khác VND","Hoàn đơn VND","Hoàn thu muộn/dư VND");}
        else if(tab.equals("foods")){rows=store.foods(r);columns=List.of("id","name","nameVariants","quantity","amount","cancelledQuantity","cancelledAmount");labels=List.of("ID món","Tên snapshot","Số tên lịch sử","Số lượng","Giá trị gốc VND","Số lượng thuộc đơn hiện hủy","Giá trị thuộc đơn hiện hủy VND");}
        else if(view.equals("sales")){rows=store.movies(r);columns=List.of("id","name","nameVariants","orders","tickets","places","ticketAmount","voidTickets");labels=List.of("ID phim","Tên snapshot","Số tên lịch sử","Đơn xác nhận","Vé thương mại phát hành","Số chỗ","Tiền vé gốc VND","Vé hiện vô hiệu trong tập đã bán");}
        else{var result=store.shows(r,"all",0,10001);if(result.total()>10000)throw new Movies.Failure(422,"report_export_limit","Vượt 10.000 dòng, hãy thu hẹp bộ lọc.");rows=result.items();cancelledShows=result.summary().get("cancelledShows");columns=List.of("id","startAt","movie","room","state","sold","capacity","occupancy");labels=List.of("ID suất","Bắt đầu UTC","Phim","Phòng","Trạng thái","Chỗ bán hợp lệ","Sức chứa snapshot","Lấp đầy %");}
        if(rows.size()>10000)throw new Movies.Failure(422,"report_export_limit","Vượt 10.000 dòng, hãy thu hẹp bộ lọc.");
        var notes=new ArrayList<String>(List.of("Cinema · "+tab+" · "+view,r.from()+" đến "+r.to()+" · Asia/Ho_Chi_Minh · "+r.grain(),"Xuất lúc "+r.asOf(),"Lọc phim="+r.movie()+"; phòng="+r.room(),"Thu ròng = thu đã ghi nhận - hoàn đã xác nhận theo ngày riêng; không phải lợi nhuận.","Bán vé/món theo Booking.ConfirmedAt; vận hành theo Showtime.StartAt. Couple: một vé thương mại, hai chỗ.","Hủy/VOID là trạng thái hiện tại của tập đơn/vé bán trong kỳ. Không phân bổ refund tổng theo món.","Tên snapshot có thể có nhiều biến thể; nhóm theo ID ổn định. Legacy thiếu sức chứa để trống, không suy đoán."));
        if (tab.equals("movies")) {
            if (view.equals("shows")) notes.add("Suất hủy theo ngày bắt đầu: " + Objects.requireNonNullElse(cancelledShows, 0));
            notes.add("Bảng hoạt động dùng ngày xác nhận, phát hành, hủy đơn và vô hiệu vé riêng. Vé vô hiệu do hủy cần cùng mốc với lần hủy đơn.");
            var activity = ticketActivity(r);
            return ReportWorkbook.write(notes,
                new ReportWorkbook.Table(null, labels, columns, rows),
                new ReportWorkbook.Table("Hoạt động đơn và vé theo kỳ", ACTIVITY_LABELS, ACTIVITY_COLUMNS, activity.rows()));
        }
        return ReportWorkbook.write(notes,labels,columns,rows);
    }
}
