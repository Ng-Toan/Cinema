package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.food.FoodStore;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcFoodStore implements FoodStore {
 @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;
    private static final String MENU = "SELECT FoodProductID,Name,Category,Description,ImageUrl,CurrentPrice,Status FROM dbo.FoodProduct";
    private static final RowMapper<Product> PRODUCT = (rs, i) -> new Product(rs.getString(1), rs.getString(2),
        rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), "AVAILABLE".equals(rs.getString(7)));
    private final JdbcTemplate jdbc;
    public JdbcFoodStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Product> menu(boolean onlyAvailable) {
        return jdbc.query(MENU + (onlyAvailable ? " WHERE Status='AVAILABLE'" : "") + " ORDER BY FoodProductID", PRODUCT);
    }
    public Product product(long id) {
        return jdbc.query(MENU + " WHERE FoodProductID=?", PRODUCT, id).stream().findFirst().orElse(null);
    }
    public void save(Long id, Product product) {
        var before=id==null?java.util.Map.<String,String>of():audits.snapshot("FoodProduct",id);
        String status = product.available() ? "AVAILABLE" : "INACTIVE";
        if (id == null) {
            id=jdbc.queryForObject("INSERT dbo.FoodProduct(Name,Category,Description,ImageUrl,CurrentPrice,Status) OUTPUT inserted.FoodProductID VALUES(?,?,?,?,?,?)",Long.class,
                product.name(), product.category(), product.description(), product.imageKey(), product.price(), status);
        } else {
            jdbc.update("UPDATE dbo.FoodProduct SET Name=?,Category=?,Description=?,ImageUrl=?,CurrentPrice=?,Status=? WHERE FoodProductID=?",
                product.name(), product.category(), product.description(), product.imageKey(), product.price(), status, id);
        }
        audits.changed(audits.requester(),before.isEmpty()?"FOOD_CREATED":"FOOD_UPDATED","FoodProduct",id,before);
    }
    public List<Lot> lots(long booking) {
        return jdbc.query("""
            SELECT BookingFoodID,FoodProductID,ProductNameSnapshot,Quantity,UnitPriceSnapshot
            FROM dbo.BookingFood WHERE BookingID=? ORDER BY BookingFoodID
            """, (rs,i) -> new Lot(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getBigDecimal(5)), booking);
    }
    public long revision(long booking) {
        return jdbc.queryForObject("SELECT FoodRevision FROM dbo.Booking WHERE BookingID=?", Long.class, booking);
    }
    public void quantity(long lot, int quantity) {
        if (quantity == 0) jdbc.update("DELETE dbo.BookingFood WHERE BookingFoodID=?", lot);
        else jdbc.update("UPDATE dbo.BookingFood SET Quantity=? WHERE BookingFoodID=?", quantity, lot);
    }
    public void add(long booking, Product product, int quantity) {
        jdbc.update("INSERT dbo.BookingFood(BookingID,FoodProductID,ProductNameSnapshot,Quantity,UnitPriceSnapshot) VALUES(?,?,?,?,?)",
            booking, Long.parseLong(product.id()), product.name(), quantity, product.price());
    }
    public BigDecimal ticketTotal(long booking) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(UnitPriceSnapshot),0) FROM dbo.BookingSeat WHERE BookingID=?", BigDecimal.class, booking);
    }
    public void total(long booking, BigDecimal total) {
        jdbc.update("UPDATE dbo.Booking SET TotalAmount=?,FoodRevision=FoodRevision+1 WHERE BookingID=?", total, booking);
    }
}
