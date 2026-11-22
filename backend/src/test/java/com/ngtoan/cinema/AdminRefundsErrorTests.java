package com.ngtoan.cinema;

import com.ngtoan.cinema.api.controller.AdminRefundsController;
import com.ngtoan.cinema.api.controller.MoviesErrors;
import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.payment.Refunds;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminRefundsErrorTests {
    @Test void cooldownReturnsActionableJsonInsteadOfAnUnhandledServerError() throws Exception {
        var refunds=mock(Refunds.class);
        when(refunds.act(1,"reconcile")).thenThrow(new Movies.Failure(409,"refund_state","Vui lòng đợi 30 giây."));
        var mvc=MockMvcBuilders.standaloneSetup(new AdminRefundsController(refunds))
            .setControllerAdvice(new MoviesErrors()).build();
        mvc.perform(post("/api/admin/refunds/1/reconcile").contentType("application/json").content("{}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("refund_state"))
            .andExpect(jsonPath("$.message").value("Vui lòng đợi 30 giây."))
            .andExpect(header().string("Cache-Control","no-store"));
    }
}
