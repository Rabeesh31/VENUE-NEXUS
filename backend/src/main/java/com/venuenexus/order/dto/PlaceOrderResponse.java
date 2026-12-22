package com.venuenexus.order.dto;
import com.venuenexus.order.entity.CustomerOrder;
import java.util.*;
public record PlaceOrderResponse(UUID id,String orderNumber,String status,long totalPaise,String currency,String idempotencyKey,List<Item> items){
 public record Item(String name,int quantity,long unitPricePaise,long lineTotalPaise,String department){}
 public static PlaceOrderResponse from(CustomerOrder o){return new PlaceOrderResponse(o.getId(),o.getOrderNumber(),o.getStatus().name(),o.getTotalPaise(),o.getCurrency(),o.getIdempotencyKey(),o.getItems().stream().map(i->new Item(i.getNameSnapshot(),i.getQuantity(),i.getUnitPricePaise(),i.getLineTotalPaise(),i.getDepartmentSnapshot())).toList());}
}
