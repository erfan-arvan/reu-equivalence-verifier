package com.example.orders;

import com.example.model.Order;
import com.example.model.LineItem;

public class OrderService extends AbstractService {
    public long total(Order o) {
        long t = 0;
        for (LineItem li : o.getItems()) {
            t += li.price() * li.quantity();
        }
        audit("total", t);
        return t + shippingFee;
    }
}
