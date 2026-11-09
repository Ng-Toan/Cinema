package com.ngtoan.cinema.application.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class OrdersTests {
    @Test void unicodeLongPayloadIsCompleteSingleLinePerLabelAndNaturallySorted() {
        var h=new OrderStore.Header("1","00000000-0000-0000-0000-000000000001","Phim Việt\r\nNam – 海",null,"Phòng 01",
            Instant.parse("2026-11-08T11:05:00Z"),"CONFIRMED","SUCCEEDED",null,BigDecimal.TEN,false,Instant.parse("2026-11-08T13:05:00Z"));
        var seats=Orders.sorted(List.of(seat("F10"),seat("F2"),seat("F1"),seat("F11"),seat("A9"),seat("A10"),seat("B1"),seat("B2")));
        var foods=new ArrayList<OrderStore.Food>();
        for(int i=0;i<10;i++) foods.add(new OrderStore.Food("Combo tiếng Việt – 海 "+i+"\u2028Đặc biệt",1,BigDecimal.TEN));
        String payload=Orders.payload(Orders.commonCode(h.bookingCode()),h,seats,foods);
        assertThat(payload.lines()).hasSize(8);
        assertThat(payload).contains("Phim: Phim Việt Nam – 海","Ngay: 08/11/2026","Gio: 18:05",
            "Ghe: A9, A10, B1, B2, F1, F2, F10, F11");
        for(int i=0;i<10;i++) assertThat(payload).contains("Combo tiếng Việt – 海 "+i+" Đặc biệt x1");
        assertThat(Orders.payload("CN-1",h,seats,List.of())).endsWith("Bap nuoc: Khong");
    }
    @Test void existingBookingUuidIsEncodedLosslesslyWithoutCollisionOrRequestTimeGeneration() {
        var seen=new HashSet<String>();
        for(int i=0;i<1000;i++) {
            String id=UUID.randomUUID().toString();String code=Orders.commonCode(id);
            assertThat(code).isEqualTo(Orders.commonCode(id.toUpperCase(Locale.ROOT)));
            assertThat(new java.math.BigInteger(code.substring(3),32)).isEqualTo(new java.math.BigInteger(id.replace("-",""),16));
            assertThat(seen.add(code)).isTrue();
        }
    }
    private OrderStore.Seat seat(String code) { return new OrderStore.Seat(code,"VIP",BigDecimal.TEN,"VALID"); }
}
