package com.ngtoan.cinema.application.food;

import java.math.BigDecimal;
import java.util.List;

public interface FoodStore {
    record Product(String id, String name, String category, String description, String imageKey,
                   BigDecimal price, boolean available) {}
    record Lot(long id, String productId, String name, int quantity, BigDecimal price) {}
    List<Product> menu(boolean onlyAvailable);
    Product product(long id);
    void save(Long id, Product product);
    List<Lot> lots(long booking);
    long revision(long booking);
    void quantity(long lot, int quantity);
    void add(long booking, Product product, int quantity);
    BigDecimal ticketTotal(long booking);
    void total(long booking, BigDecimal total);
}
