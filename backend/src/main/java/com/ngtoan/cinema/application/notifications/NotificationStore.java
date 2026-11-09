package com.ngtoan.cinema.application.notifications;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public interface NotificationStore {
    record Context(long account,long booking,String title,BigDecimal amount,int tickets,String reason) {}
    void lock(boolean write);
    Context booking(long id);
    Context refund(long id);
    List<Context> cancelledShow(long show);
    void emit(UUID event,String kind,String title,String content,String targetType,String reference,String category,boolean action,Long booking,Long owner,boolean admins,Long actor);
    Notifications.Summary summary(long account);
    long count(long account,boolean unread,String group);
    List<Notifications.Item> list(long account,boolean unread,String group,int page,int size);
    int read(long account,long id,LocalDateTime now);
    boolean readAll(long account,long through,LocalDateTime now);
    void readEvent(long account);
}
