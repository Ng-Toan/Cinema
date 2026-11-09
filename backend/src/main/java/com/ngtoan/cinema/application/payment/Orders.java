package com.ngtoan.cinema.application.payment;

import com.ngtoan.cinema.application.movies.Movies;
import java.math.BigInteger;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class Orders {
    public record ElectronicTicket(String code,String payload) {}
    public record Presentation(OrderStore.Header info,List<OrderStore.Seat> seats,List<OrderStore.Food> foods,
                               int ticketCount,int places,boolean showStarted,boolean showEnded,ElectronicTicket electronicTicket) {}
    public record Card(OrderStore.Header info,List<OrderStore.Seat> seats,int ticketCount,int places,boolean showStarted) {}
    public record Page(List<Card> items,long total,int page,int size,String tab) {}
    private final OrderStore store;
    private final Clock clock;
    public Orders(OrderStore store,Clock clock) { this.store=store;this.clock=clock; }

    public Page page(long owner,String tab,int page,int size) {
        if (!Set.of("ALL","UPCOMING","HISTORY").contains(tab) || page<0 || page>1000000 || size<1 || size>50)
            throw new Movies.Failure(400,"invalid_orders_query","Bộ lọc hoặc trang đơn không hợp lệ.");
        var now=clock.instant();
        var slice=store.page(owner,tab,page,size,now);
        var seats=new HashMap<String,List<OrderStore.Seat>>();
        store.seats(slice.items().stream().map(OrderStore.Header::id).toList(),seats);
        return new Page(slice.items().stream().map(h->{
            var lines=sorted(seats.getOrDefault(h.id(),List.of()));
            return new Card(h,lines,ticketCount(lines),lines.size(),!h.startAt().isAfter(now));
        }).toList(),slice.total(),page,size,tab);
    }

    public Presentation detail(long owner,long booking) {
        var h=store.header(owner,booking);
        if(h==null) throw new Movies.Failure(404,"not_found","Không tìm thấy đơn của bạn.");
        var lines=new HashMap<String,List<OrderStore.Seat>>();
        store.seats(List.of(h.id()),lines);
        var seats=sorted(lines.getOrDefault(h.id(),List.of()));
        var foods=store.foods(booking);
        var now=clock.instant();
        boolean started=!h.startAt().isAfter(now),ended=!h.endAt().isAfter(now);
        // A single common ticket represents every physical seat, never a partially valid set.
        boolean visible="CONFIRMED".equals(h.bookingStatus()) && !ended && !seats.isEmpty()
            && seats.stream().allMatch(s->"VALID".equals(s.ticketStatus()));
        String code=commonCode(h.bookingCode());
        return new Presentation(h,seats,foods,ticketCount(seats),seats.size(),started,ended,
            visible?new ElectronicTicket(code,payload(code,h,seats,foods)):null);
    }

    static int ticketCount(List<OrderStore.Seat> seats) {
        // Couple has two physical Ticket rows, the second carries a zero price snapshot.
        return (int)seats.stream().filter(s->s.price().signum()>0).count();
    }
    static List<OrderStore.Seat> sorted(List<OrderStore.Seat> seats) {
        return seats.stream().sorted((a,b)->natural(a.code(),b.code())).toList();
    }
    static int natural(String a,String b) {
        var pattern=java.util.regex.Pattern.compile("\\d+|\\D+");
        var one=pattern.matcher(a);var two=pattern.matcher(b);
        while(one.find() && two.find()) {
            String x=one.group(),y=two.group();
            int cmp=Character.isDigit(x.charAt(0)) && Character.isDigit(y.charAt(0))?
                new BigInteger(x).compareTo(new BigInteger(y)):x.compareToIgnoreCase(y);
            if(cmp!=0) return cmp;
        }
        return a.compareTo(b);
    }
    static String commonCode(String uuid) {
        // Lossless base-32 representation of the existing UNIQUE BookingCode; no truncation/collision.
        return "CN-"+new BigInteger(uuid.replace("-",""),16).toString(32).toUpperCase(Locale.ROOT);
    }
    private static String clean(String value) { return value.replaceAll("\\R+"," ").strip(); }
    static String payload(String code,OrderStore.Header h,List<OrderStore.Seat> seats,List<OrderStore.Food> foods) {
        var time=h.startAt().atZone(ZoneId.of("Asia/Ho_Chi_Minh"));
        return "CINEMA\nMa ve: "+code+"\nPhim: "+clean(h.title())+
            "\nNgay: "+time.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))+
            "\nGio: "+time.format(DateTimeFormatter.ofPattern("HH:mm"))+
            "\nPhong: "+clean(h.room())+"\nGhe: "+String.join(", ",seats.stream().map(s->clean(s.code())).toList())+
            "\nBap nuoc: "+(foods.isEmpty()?"Khong":String.join("; ",foods.stream().map(f->clean(f.name())+" x"+f.quantity()).toList()));
    }
}
