package com.venuenexus.order.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.order.entity.OrderStatus;
import org.springframework.stereotype.Component;

/** Enforces the Sprint 2 rule: only PLACED orders remain editable. */
@Component
public class OrderCutoffPolicy {
    public void assertEditable(OrderStatus status) {
        if (status != OrderStatus.PLACED) {
            throw new ApiException(ErrorCode.ORDER_CUTOFF_PASSED,
                    "This order is no longer editable; place a new order for additional items.");
        }
    }
}
