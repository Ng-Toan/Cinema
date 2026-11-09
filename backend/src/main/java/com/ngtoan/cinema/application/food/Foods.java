package com.ngtoan.cinema.application.food;

import com.ngtoan.cinema.application.booking.SeatHoldStore;
import com.ngtoan.cinema.application.movies.*;
import com.ngtoan.cinema.application.showtimes.ShowtimeStore;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class Foods {

    public record Input(String name, String category, String description, String imageKey, BigDecimal price, Boolean available) {}
    public record Change(String revision, Integer generation, Map<String,BigDecimal> quantities, Map<String,BigDecimal> confirmedPrices) {}
    public record Quote(String productId, String name, int added, BigDecimal price) {}
    public record Order(String revision, List<FoodStore.Lot> items, BigDecimal ticketTotal, BigDecimal foodTotal, BigDecimal total) {}
    public record Result(Order order, List<Quote> quote) {}
    private static final Set<String> CATEGORIES = Set.of("POPCORN", "DRINK", "COMBO");
    private final FoodStore store;
    private final SeatHoldStore holds;
    private final ShowtimeStore schedule;
    private final MovieStore assets;
    private final MovieImages images;
    private final Clock clock;

    public Foods(FoodStore store, SeatHoldStore holds, ShowtimeStore schedule, MovieStore assets, MovieImages images, Clock clock) {
        this.store=store; this.holds=holds; this.schedule=schedule; this.assets=assets; this.images=images; this.clock=clock;
    }

    @Transactional(readOnly=true)
    public List<FoodStore.Product> menu(boolean customer) { return store.menu(customer); }

    public void save(Long id, Input input) {
        schedule.lockSchedule();
        var previous = id == null ? null : store.product(id);
        if (id != null && previous == null) throw failure(404, "food_missing", "Không tìm thấy món.");
        String name = input.name() == null ? "" : input.name().strip();
        String description = input.description() == null ? "" : input.description().strip();
        BigDecimal price = input.price();
        if (name.isEmpty() || name.length()>150 || description.length()>1000 || input.category()==null ||
            !CATEGORIES.contains(input.category()) || input.available()==null ||
            ("COMBO".equals(input.category()) && description.isEmpty()) ||
            price==null || price.signum()<=0 || price.compareTo(new BigDecimal("1000000000000"))>=0 ||
            price.stripTrailingZeros().scale()>0)
            throw failure(400,"invalid_food","Kiểm tra tên, nhóm, thành phần combo và giá VND nguyên dương.");
        String key = input.imageKey();
        if (key != null && !key.isBlank()) {
            if (!key.matches("[a-f0-9-]{36}") || assets.asset(key,true)==null || !images.exists(key) ||
                ((previous==null || !key.equals(previous.imageKey())) && assets.referenced(key,false)))
                throw failure(400,"invalid_food_image","Ảnh không hợp lệ hoặc đã được sử dụng.");
        } else key=null;
        store.save(id,new FoodStore.Product(null,name,input.category(),description,key,price,input.available()));
    }

    public Order read(long owner,long booking) {
        schedule.lockSchedule();
        require(owner,booking);
        return order(booking);
    }

    public Result change(long owner,long booking,Change change) {
        schedule.lockSchedule();
        var hold=require(owner,booking);
        var before=order(booking);
        if (!before.revision().equals(change.revision()) || !Objects.equals(hold.generation(),change.generation()))
            throw failure(409,"food_changed","Đơn đã thay đổi ở phiên khác. Vui lòng tải lại.");
        if (holds.paymentStarted(booking)) throw failure(409,"payment_started","Đơn đã bắt đầu thanh toán.");
        var submitted=change.quantities();
        if (submitted==null || submitted.size()>100 || submitted.values().stream().anyMatch(n->n==null ||
            n.signum()<0 || n.compareTo(BigDecimal.TEN)>0 || n.stripTrailingZeros().scale()>0)
            || submitted.values().stream().mapToInt(BigDecimal::intValueExact).sum()>10)
            throw failure(400,"food_limit","Mỗi đơn chọn tối đa 10 món với số lượng nguyên không âm.");
        var wanted=new LinkedHashMap<String,Integer>();
        submitted.forEach((id,count)->{ parseId(id); wanted.put(id,count.intValueExact()); });
        var current=new LinkedHashMap<String,Integer>();
        for (var lot:before.items()) current.merge(lot.productId(),lot.quantity(),Integer::sum);
        var additions=new LinkedHashMap<FoodStore.Product,Integer>();
        var quotes=new ArrayList<Quote>();
        for (var item:wanted.entrySet()) {
            int added=item.getValue()-current.getOrDefault(item.getKey(),0);
            if (added<=0) continue;
            var product=store.product(parseId(item.getKey()));
            if (product==null || !product.available())
                throw failure(409,"food_unavailable", "Món "+(product==null?item.getKey():product.name())+" đã ngừng bán.");
            var confirmed=change.confirmedPrices()==null?null:change.confirmedPrices().get(item.getKey());
            if (confirmed==null || confirmed.compareTo(product.price())!=0)
                quotes.add(new Quote(product.id(),product.name(),added,product.price()));
            additions.put(product,added);
        }
        if (!quotes.isEmpty()) return new Result(before,quotes);
        require(owner,booking);
        boolean changed=!additions.isEmpty();
        for (var lot:before.items().reversed()) {
            int remove=Math.min(lot.quantity(), Math.max(0,current.get(lot.productId())-wanted.getOrDefault(lot.productId(),0)));
            if (remove>0) {
                store.quantity(lot.id(),lot.quantity()-remove);
                current.merge(lot.productId(),-remove,Integer::sum);
                changed=true;
            }
        }
        additions.forEach((product,count)->store.add(booking,product,count));
        if (changed) store.total(booking,order(booking).total());
        return new Result(order(booking),List.of());
    }

    private SeatHoldStore.Hold require(long owner,long id) {
        var hold=holds.hold(id);
        if (hold==null || hold.owner()!=owner) throw failure(404,"booking_missing","Không tìm thấy đơn.");
        if (!"PENDING_PAYMENT".equals(hold.status()) || !hold.expiry().isAfter(LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC)))
            throw failure(409,"hold_expired","Lượt giữ đã kết thúc. Vui lòng chọn ghế lại.");
        return hold;
    }
    private Order order(long id) {
        var lots=store.lots(id);
        var tickets=store.ticketTotal(id);
        var food=lots.stream().map(lot->lot.price().multiply(BigDecimal.valueOf(lot.quantity()))).reduce(BigDecimal.ZERO,BigDecimal::add);
        return new Order(Long.toString(store.revision(id)),lots,tickets,food,tickets.add(food));
    }
    private static long parseId(String id) {
        try {
            long value=Long.parseLong(id);
            if (value>0 && Long.toString(value).equals(id)) return value;
        } catch (NumberFormatException ignored) { }
        throw failure(400,"invalid_food_id","Mã món không hợp lệ.");
    }
    private static Movies.Failure failure(int status,String code,String message) { return new Movies.Failure(status,code,message); }
}
