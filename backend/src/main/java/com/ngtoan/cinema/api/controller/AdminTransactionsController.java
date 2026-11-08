package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.payment.AdminTransactionStore.Kind;
import com.ngtoan.cinema.application.payment.AdminTransactions;
import com.ngtoan.cinema.application.payment.Payments;
import java.util.Locale;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/transactions")
public class AdminTransactionsController {
    private final AdminTransactions transactions;

    private final Payments payments;
    public AdminTransactionsController(AdminTransactions transactions, Payments payments) {
        this.transactions=transactions;
        this.payments=payments;
    }

    @GetMapping("/{entity}")
    ResponseEntity<?> list(@PathVariable String entity,@RequestParam(required=false) Long booking,
                           @RequestParam(required=false) Long account,@RequestParam(required=false) Long before) {
        return response(transactions.list(kind(entity),booking,account,before));
    }

    @GetMapping("/{entity}/{id}")
    ResponseEntity<?> detail(@PathVariable String entity,@PathVariable long id) {
        return response(transactions.detail(kind(entity),id));
    }

    @PostMapping("/payments/{id}/reconcile")
    ResponseEntity<?> reconcile(@PathVariable long id) {
        var payment=transactions.detail(Kind.PAYMENTS,id).selected();
        payments.reconcileOne(payment.code().replace("-","").toLowerCase(Locale.ROOT));
        return response(transactions.detail(Kind.PAYMENTS,id));
    }

    private static Kind kind(String entity) {
        try { return Kind.valueOf(entity.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException error) {
            throw new Movies.Failure(404,"transaction_kind","Không tìm thấy nhóm giao dịch.");
        }
    }

    private static ResponseEntity<?> response(Object value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
