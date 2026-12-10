package com.example.orders;

import com.example.model.Order;
import com.example.model.LineItem;

public class OrderService extends AbstractService {
    public long total(Order order) {
        long runningTotal = 0;
        for (LineItem item : order.getItems()) {
            runningTotal += item.price() * item.quantity();
        }
        audit("total", runningTotal);
        return runningTotal + shippingFee;
    }
}
