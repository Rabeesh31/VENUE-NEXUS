import { useEffect, useState } from "react";
import type { CartNotice, CartResponse } from "../../types/domain";
import { formatInrFromPaise } from "../../utils/format";
import Modal from "../../components/shared/Modal";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";

interface CartDrawerProps {
  isOpen: boolean;
  onClose: () => void;
  cart: CartResponse;
  recalculating: boolean;
  submittingOrder: boolean;
  cartError: { message: string; traceId?: string } | null;
  notices: CartNotice[];
  onDismissError: () => void;
  onDismissNotices: () => void;
  onUpdateQuantity: (menuItemId: string, nextQuantity: number) => void;
  onUpdateNotes: (menuItemId: string, notes: string) => void;
  onRemoveItem: (menuItemId: string) => void;
  onPlaceOrder: (draftNotes: Record<string, string>) => void;
}

export default function CartDrawer({
  isOpen,
  onClose,
  cart,
  recalculating,
  submittingOrder,
  cartError,
  notices,
  onDismissError,
  onDismissNotices,
  onUpdateQuantity,
  onUpdateNotes,
  onRemoveItem,
  onPlaceOrder
}: CartDrawerProps) {
  const [draftNotes, setDraftNotes] = useState<Record<string, string>>({});

  useEffect(() => {
    const synced: Record<string, string> = {};
    for (const item of cart.items) {
      synced[item.menuItemId] = item.notes || "";
    }
    setDraftNotes(synced);
  }, [cart.items]);

  return (
    <Modal
      isOpen={isOpen}
      onClose={submittingOrder ? () => {} : onClose}
      title="Your Cart"
      maxWidth="520px"
      closeOnEscape={!submittingOrder}
      closeOnBackdrop={!submittingOrder}
    >
      <div className="vn-cart-container">
        {notices.map((notice, index) => (
          <Alert
            key={`${notice.code}-${index}`}
            type="warning"
            message={notice.message}
            onDismiss={onDismissNotices}
          />
        ))}

        {cartError && (
          <Alert
            type="error"
            message={cartError.message}
            traceId={cartError.traceId}
            onDismiss={onDismissError}
          />
        )}

        {cart.items.length === 0 ? (
          <EmptyState
            title="Your cart is empty"
            message="Add items from the menu to start your order."
            actionLabel="Browse menu"
            onAction={onClose}
            icon="🛒"
          />
        ) : (
          <>
            <ul className="vn-cart-list" aria-label="Cart items">
              {cart.items.map((item) => {
                const notesValue = draftNotes[item.menuItemId] ?? item.notes ?? "";
                const notesInputId = `cart-notes-${item.menuItemId}`;

                return (
                  <li key={item.menuItemId} className="vn-cart-item">
                    <div className="vn-cart-item-header">
                      <div>
                        <strong className="vn-cart-item-name">{item.name}</strong>
                        <p className="muted vn-cart-unit-price">
                          {formatInrFromPaise(item.unitPricePaise)} each · Line{" "}
                          {formatInrFromPaise(item.lineTotalPaise)}
                        </p>
                      </div>
                      <button
                        type="button"
                        className="danger-outline-button vn-touch-target"
                        onClick={() => onRemoveItem(item.menuItemId)}
                        disabled={submittingOrder || recalculating}
                        aria-label={`Remove ${item.name} from cart`}
                      >
                        Remove
                      </button>
                    </div>

                    <div className="vn-cart-controls">
                      <div className="vn-stepper" role="group" aria-label={`Quantity for ${item.name}`}>
                        <button
                          type="button"
                          className="secondary-button vn-touch-target vn-stepper-btn"
                          onClick={() =>
                            onUpdateQuantity(item.menuItemId, Math.max(1, item.quantity - 1))
                          }
                          disabled={item.quantity <= 1 || submittingOrder || recalculating}
                          aria-label={`Decrease ${item.name} quantity`}
                        >
                          −
                        </button>
                        <span
                          className="vn-stepper-value"
                          aria-live="polite"
                          data-testid={`qty-${item.menuItemId}`}
                        >
                          {item.quantity}
                        </span>
                        <button
                          type="button"
                          className="secondary-button vn-touch-target vn-stepper-btn"
                          onClick={() =>
                            onUpdateQuantity(item.menuItemId, Math.min(20, item.quantity + 1))
                          }
                          disabled={item.quantity >= 20 || submittingOrder || recalculating}
                          aria-label={`Increase ${item.name} quantity`}
                        >
                          +
                        </button>
                      </div>

                      <div className="vn-cart-notes-group">
                        <label htmlFor={notesInputId} className="vn-form-hint">
                          Notes (optional)
                        </label>
                        <input
                          id={notesInputId}
                          type="text"
                          className="vn-touch-target"
                          maxLength={200}
                          placeholder="e.g. Less spicy, no onion"
                          value={notesValue}
                          disabled={submittingOrder}
                          onChange={(e) =>
                            setDraftNotes((prev) => ({
                              ...prev,
                              [item.menuItemId]: e.target.value
                            }))
                          }
                          onBlur={() => {
                            if (notesValue !== (item.notes || "")) {
                              onUpdateNotes(item.menuItemId, notesValue);
                            }
                          }}
                        />
                      </div>
                    </div>
                  </li>
                );
              })}
            </ul>

            <div className="vn-cart-summary">
              <div className="vn-cart-total-row" aria-live="polite" aria-atomic="true">
                <span>Server-confirmed total</span>
                <strong className="vn-cart-total-amount" data-testid="cart-server-total">
                  {recalculating
                    ? "Updating total…"
                    : `Total ${formatInrFromPaise(cart.totalPaise)}`}
                </strong>
              </div>

              <button
                type="button"
                className="primary-button full-width vn-touch-target"
                onClick={() => onPlaceOrder(draftNotes)}
                disabled={submittingOrder || recalculating || cart.items.length === 0}
              >
                {submittingOrder ? "Placing your order…" : "Place order"}
              </button>
            </div>
          </>
        )}
      </div>
    </Modal>
  );
}
