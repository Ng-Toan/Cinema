package com.ngtoan.cinema.application.payment;

import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.payment.AdminTransactionStore.Kind;
import com.ngtoan.cinema.application.payment.AdminTransactionStore.Row;
import com.ngtoan.cinema.application.showtimes.ShowtimeStore;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminTransactions {
    public record Page(List<Row> rows, String next) {}
    public record Detail(Row selected, Row booking, List<AdminTransactionStore.Line> lines, List<Row> tickets,
                         List<Row> payments, List<RefundStore.Refund> refunds,boolean automaticProcessingEnabled) {}

    private final AdminTransactionStore store;
    private final RefundStore refunds;
    private final ShowtimeStore schedule;
    private final PaymentGateway gateway;

    public AdminTransactions(AdminTransactionStore store, RefundStore refunds, ShowtimeStore schedule,PaymentGateway gateway) {
        this.store=store;
        this.refunds=refunds;
        this.schedule=schedule;
        this.gateway=gateway;
    }

    public Page list(Kind kind, Long booking, Long account, Long before) {
        var rows=store.list(kind,null,booking,account,before,101);
        return rows.size()>100?new Page(rows.subList(0,100),rows.get(99).id()):new Page(rows,null);
    }

    @Transactional
    public Detail detail(Kind kind, long id) {
        schedule.lockSchedule();
        var selected=required(kind,id);
        long booking=Long.parseLong(selected.bookingId());
        return new Detail(selected,kind==Kind.BOOKINGS?selected:required(Kind.BOOKINGS,booking),store.lines(booking),
            store.list(Kind.TICKETS,null,booking,null,null,0),store.list(Kind.PAYMENTS,null,booking,null,null,0),refunds.list(booking),gateway.automaticProcessingEnabled());
    }

    private Row required(Kind kind,long id) {
        return store.list(kind,id,null,null,null,1).stream().findFirst()
            .orElseThrow(()->new Movies.Failure(404,"transaction_missing","Không tìm thấy bản ghi."));
    }
}
