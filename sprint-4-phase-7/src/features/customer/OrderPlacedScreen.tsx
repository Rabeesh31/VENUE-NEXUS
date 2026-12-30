import type { CustomerOrder } from "../../types/domain";
import { formatInrFromPaise } from "../../utils/format";
import StatusBadge from "../../components/shared/StatusBadge";

interface OrderPlacedScreenProps {
  order: CustomerOrder;
  cutoffPassed?: boolean;
  onAddMoreItems: () => void;
  onViewOrders: () => void;
  onRequestEndSession: () => void;
}

export default function OrderPlacedScreen({
  order,
  cutoffPassed = false,
  onAddMoreItems,
  onViewOrders,
  onRequestEndSession
}: OrderPlacedScreenProps) {
  return (
    <section className="vn-customer-shell" aria-label="Order placed">
      <header className="vn-customer-header">
        <div>
          <p className="eyebrow">ORDER CONFIRMATION</p>
          <h1>Order {order.orderNumber}</h1>
        </div>
        <button
          type="button"
          className="danger-outline-button vn-touch-target"
          onClick={onRequestEndSession}
        >
          End Session
        </button>
      </header>

      <div className="vn-order-card">
        <div className="vn-order-status-row">
          <StatusBadge status={order.status} labelOverride="Order received" />
          <span className="muted">
            Placed at {new Date(order.placedAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}
          </span>
        </div>

        <ul className="vn-order-items-list" aria-label="Ordered items">
          {order.items.map((item) => (
            <li key={item.id} className="vn-order-item-row">
              <div>
                <strong>
                  {item.quantity} × {item.nameSnapshot}
                </strong>
                {item.notes && <p className="vn-form-hint">Note: {item.notes}</p>}
              </div>
              <span>{formatInrFromPaise(item.unitPricePaise * item.quantity)}</span>
            </li>
          ))}
        </ul>

        <div className="vn-order-total-row">
          <strong>Total</strong>
          <strong data-testid="order-total-amount">{formatInrFromPaise(order.totalPaise)}</strong>
        </div>

        {cutoffPassed && (
          <p className="vn-policy-help muted">
            Order cutoff has passed for edits; selecting <strong>Add more items</strong> will start a new order.
          </p>
        )}

        <div className="vn-order-actions">
          <button
            type="button"
            className="primary-button vn-touch-target"
            onClick={onAddMoreItems}
          >
            Add more items
          </button>
          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={onViewOrders}
          >
            View orders
          </button>
          <button
            type="button"
            className="danger-outline-button vn-touch-target"
            onClick={onRequestEndSession}
          >
            End Session
          </button>
        </div>
      </div>
    </section>
  );
}
