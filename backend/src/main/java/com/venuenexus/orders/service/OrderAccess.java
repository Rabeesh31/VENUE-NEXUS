package com.venuenexus.orders.service;

/** Resolve a verified staff identity or customer session (including read-only order view).
 * Never trust caller-supplied identity, tenant or department headers. */
public interface OrderAccess {
    Orders.Caller current();

    default boolean allows(Orders.Caller caller, String operation) {
        if (!current().equals(caller)) return false;
        if (caller.actor() == Orders.Actor.CUSTOMER) {
            return operation.equals("READ") || (!caller.readOnly() &&
                    (operation.equals("CANCEL") || operation.equals("PLACE")));
        }
        if (caller.actor() != Orders.Actor.STAFF || operation.equals("PLACE")) return false;
        if (operation.equals("READ") || operation.equals("CANCEL")) operation = "ORDER_MANAGE";
        return caller.permissions().contains(Orders.Permission.valueOf(operation));
    }
}
