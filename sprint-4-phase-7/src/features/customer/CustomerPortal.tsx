import { useCallback, useEffect, useRef, useState } from "react";
import type {
  CartNotice,
  CartResponse,
  CustomerOrder,
  CustomerSession,
  MenuItem,
  MenuResponse
} from "../../types/domain";
import * as apiClient from "../../services/apiClient";
import { ApiClientError } from "../../services/apiClient";
import { formatInrFromPaise, generateUuid } from "../../utils/format";
import MenuScreen from "./MenuScreen";
import CartDrawer from "./CartDrawer";
import OrderPlacedScreen from "./OrderPlacedScreen";
import EndSessionDialog, { type EndSessionVariant } from "../../components/shared/EndSessionDialog";
import Modal from "../../components/shared/Modal";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import StatusBadge from "../../components/shared/StatusBadge";
import AiAssistantSheet from "../ai/AiAssistantSheet";

export default function CustomerPortal() {
  const [session, setSession] = useState<CustomerSession | null>(null);
  const [menu, setMenu] = useState<MenuResponse | null>(null);
  const [cart, setCart] = useState<CartResponse>({
    sessionId: "",
    items: [],
    totalPaise: 0,
    currency: "INR",
    notices: []
  });
  const [orders, setOrders] = useState<CustomerOrder[]>([]);
  const [latestOrder, setLatestOrder] = useState<CustomerOrder | null>(null);

  const [loadingMenu, setLoadingMenu] = useState(true);
  const [menuError, setMenuError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);

  const [cartOpen, setCartOpen] = useState(false);
  const [addingItemId, setAddingItemId] = useState<string | null>(null);
  const [recalculatingCart, setRecalculatingCart] = useState(false);
  const [submittingOrder, setSubmittingOrder] = useState(false);
  const [cartError, setCartError] = useState<{ message: string; traceId?: string } | null>(null);
  const [cartNotices, setCartNotices] = useState<CartNotice[]>([]);

  const [ordersModalOpen, setOrdersModalOpen] = useState(false);
  const [loadingOrders, setLoadingOrders] = useState(false);
  const [ordersError, setOrdersError] = useState<{ message: string; traceId?: string } | null>(null);

  const [endDialogOpen, setEndDialogOpen] = useState(false);
  const [endingSession, setEndingSession] = useState(false);
  const [sessionEndedMessage, setSessionEndedMessage] = useState<{ heading: string; body: string } | null>(null);

  // Sprint 4 AI flags (recommendations & menu assistant)
  const [suggestedItems, setSuggestedItems] = useState<MenuItem[]>([]);
  const [menuAiEnabled, setMenuAiEnabled] = useState(false);
  const [aiChatOpen, setAiChatOpen] = useState(false);

  // Holds the Idempotency-Key for the current pending order submission attempt.
  const idempotencyKeyRef = useRef<string | null>(null);

  const handleSessionTermination = useCallback((code?: string) => {
    setCartOpen(false);
    setOrdersModalOpen(false);
    setEndDialogOpen(false);
    setCart({
      sessionId: "",
      items: [],
      totalPaise: 0,
      currency: "INR",
      notices: []
    });
    setLatestOrder(null);
    setMenu(null);
    if (code === "SESSION_EXPIRED") {
      setSessionEndedMessage({
        heading: "Session ended due to inactivity",
        body: "For your safety we ended your session. Scan the QR code to start again."
      });
    } else {
      setSessionEndedMessage({
        heading: "Session ended",
        body: "You ended your session. Scan the QR code to start again."
      });
    }
  }, []);

  const loadInitialData = useCallback(async () => {
    setLoadingMenu(true);
    setMenuError(null);
    try {
      const sess = await apiClient.getCustomerSession();
      setSession(sess);
      if (sess.state !== "ACTIVE") {
        handleSessionTermination(sess.state === "EXPIRED" ? "SESSION_EXPIRED" : undefined);
        return;
      }
      const [menuRes, cartRes, ordersRes, recsRes, flagsRes] = await Promise.all([
        apiClient.getCustomerMenu(),
        apiClient.getCustomerCart(),
        apiClient.getCustomerOrders(),
        apiClient.getAiRecommendations(sess.venueId).catch(() => null),
        apiClient.getAiFlags(sess.venueId).catch(() => [])
      ]);
      setMenu(menuRes);
      setCart(cartRes);
      setOrders(ordersRes);
      setSuggestedItems(recsRes?.enabled ? recsRes.items : []);
      const locFlag = flagsRes.find((f) => f.locationId === sess.venueId);
      setMenuAiEnabled(Boolean(locFlag?.flags["ai.chat"]));
      if (cartRes.notices.length > 0) {
        setCartNotices(cartRes.notices);
      }
    } catch (err) {
      if (err instanceof ApiClientError) {
        if (err.errorData.code === "SESSION_EXPIRED" || err.errorData.code === "SESSION_NOT_ACTIVE") {
          handleSessionTermination(err.errorData.code);
          return;
        }
        setMenuError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setMenuError({ message: "Unable to load menu. Please try again." });
      }
    } finally {
      setLoadingMenu(false);
    }
  }, [handleSessionTermination]);

  useEffect(() => {
    loadInitialData();
  }, [loadInitialData]);

  function applyCartResponse(res: CartResponse) {
    setCart(res);
    idempotencyKeyRef.current = null;
    if (res.notices.length > 0) {
      setCartNotices(res.notices);
    }
  }

  function handleCartOrSessionError(err: unknown) {
    if (err instanceof ApiClientError) {
      if (err.errorData.code === "SESSION_EXPIRED" || err.errorData.code === "SESSION_NOT_ACTIVE") {
        handleSessionTermination(err.errorData.code);
        return;
      }
      setCartError({
        message: err.errorData.message,
        traceId: err.errorData.traceId
      });
      if (err.errorData.code === "ITEM_UNAVAILABLE" || err.errorData.code === "PRICE_CHANGED") {
        apiClient
          .getCustomerCart()
          .then((fresh) => {
            setCart(fresh);
            idempotencyKeyRef.current = null;
          })
          .catch(() => {});
        apiClient
          .getCustomerMenu()
          .then(setMenu)
          .catch(() => {});
      }
      return;
    }
    setCartError({ message: "Something went wrong updating your cart. Please try again." });
  }

  async function handleAddToCart(item: MenuItem) {
    setAddingItemId(item.id);
    setCartError(null);
    try {
      const updated = await apiClient.addToCustomerCart(item.id, 1, "");
      applyCartResponse(updated);
    } catch (err) {
      handleCartOrSessionError(err);
      setCartOpen(true);
    } finally {
      setAddingItemId(null);
    }
  }

  async function handleUpdateQuantity(menuItemId: string, nextQuantity: number) {
    const clamped = Math.min(20, Math.max(1, nextQuantity));
    setRecalculatingCart(true);
    setCartError(null);
    try {
      const updated = await apiClient.updateCustomerCartItem(menuItemId, { quantity: clamped });
      applyCartResponse(updated);
    } catch (err) {
      handleCartOrSessionError(err);
    } finally {
      setRecalculatingCart(false);
    }
  }

  async function handleUpdateNotes(menuItemId: string, notes: string) {
    setCartError(null);
    try {
      const updated = await apiClient.updateCustomerCartItem(menuItemId, { notes });
      setCart(updated);
    } catch (err) {
      handleCartOrSessionError(err);
    }
  }

  async function handleRemoveItem(menuItemId: string) {
    setRecalculatingCart(true);
    setCartError(null);
    try {
      const updated = await apiClient.removeCustomerCartItem(menuItemId);
      applyCartResponse(updated);
    } catch (err) {
      handleCartOrSessionError(err);
    } finally {
      setRecalculatingCart(false);
    }
  }

  async function handlePlaceOrder(draftNotes: Record<string, string> = {}) {
    if (submittingOrder || cart.items.length === 0) return;

    setSubmittingOrder(true);
    setCartError(null);

    // Generate a new Idempotency-Key for every distinct order submission
    if (!idempotencyKeyRef.current) {
      idempotencyKeyRef.current = generateUuid();
    }

    try {
      const order = await apiClient.placeCustomerOrder(
        cart.items.map((item) => {
          const note = (draftNotes[item.menuItemId] ?? item.notes ?? "").trim();
          return {
            menuItemId: item.menuItemId,
            quantity: item.quantity,
            notes: note || undefined,
            expectedPricePaise: item.unitPricePaise
          };
        }),
        idempotencyKeyRef.current
      );

      idempotencyKeyRef.current = null;
      setLatestOrder(order);
      setOrders((prev) => [order, ...prev.filter((o) => o.orderId !== order.orderId)]);
      setCart({
        sessionId: cart.sessionId,
        items: [],
        totalPaise: 0,
        currency: "INR",
        notices: []
      });
      setCartNotices([]);
      setCartOpen(false);
    } catch (err) {
      handleCartOrSessionError(err);
    } finally {
      setSubmittingOrder(false);
    }
  }

  async function handleOpenOrders() {
    setOrdersModalOpen(true);
    setLoadingOrders(true);
    setOrdersError(null);
    try {
      const list = await apiClient.getCustomerOrders();
      setOrders(list);
    } catch (err) {
      if (err instanceof ApiClientError) {
        if (err.errorData.code === "SESSION_EXPIRED" || err.errorData.code === "SESSION_NOT_ACTIVE") {
          handleSessionTermination(err.errorData.code);
          return;
        }
        setOrdersError({ message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setOrdersError({ message: "Unable to load your orders." });
      }
    } finally {
      setLoadingOrders(false);
    }
  }

  async function handleConfirmEndSession() {
    setEndingSession(true);
    try {
      await apiClient.endCustomerSession("MANUAL");
      handleSessionTermination();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setCartError({ message: err.errorData.message, traceId: err.errorData.traceId });
      }
      setEndDialogOpen(false);
    } finally {
      setEndingSession(false);
    }
  }

  function getEndSessionVariant(): EndSessionVariant {
    if (orders.length > 0) return "orders_unpaid";
    if (cart.items.length > 0) return "items_in_cart";
    return "empty_cart";
  }

  const cartCount = cart.items.reduce((sum, i) => sum + i.quantity, 0);

  if (sessionEndedMessage) {
    return (
      <section className="vn-customer-shell" aria-label="Session ended">
        <div className="vn-order-card">
          <EmptyState
            title={sessionEndedMessage.heading}
            message={sessionEndedMessage.body}
            icon="👋"
          />
        </div>
      </section>
    );
  }

  return (
    <>
      {latestOrder ? (
        <OrderPlacedScreen
          order={latestOrder}
          cutoffPassed={Boolean(session?.cutoffPassed)}
          onAddMoreItems={() => setLatestOrder(null)}
          onViewOrders={handleOpenOrders}
          onRequestEndSession={() => setEndDialogOpen(true)}
        />
      ) : (
        <MenuScreen
          venueName={menu?.venueName || session?.venueName || "Venue Nexus"}
          tableName={menu?.resourceName || session?.resourceName || "Table"}
          categories={menu?.categories || []}
          items={menu?.items || []}
          suggestedItems={suggestedItems}
          menuAiEnabled={menuAiEnabled}
          onOpenMenuAssistant={() => setAiChatOpen(true)}
          cartCount={cartCount}
          cartTotalPaise={cart.totalPaise}
          loading={loadingMenu}
          error={menuError}
          addingItemId={addingItemId}
          onRetry={loadInitialData}
          onAddToCart={handleAddToCart}
          onOpenCart={() => setCartOpen(true)}
          onOpenOrders={handleOpenOrders}
          onRequestEndSession={() => setEndDialogOpen(true)}
          hasPlacedOrders={orders.length > 0}
        />
      )}

      <CartDrawer
        isOpen={cartOpen}
        onClose={() => setCartOpen(false)}
        cart={cart}
        recalculating={recalculatingCart}
        submittingOrder={submittingOrder}
        cartError={cartError}
        notices={cartNotices}
        onDismissError={() => setCartError(null)}
        onDismissNotices={() => setCartNotices([])}
        onUpdateQuantity={handleUpdateQuantity}
        onUpdateNotes={handleUpdateNotes}
        onRemoveItem={handleRemoveItem}
        onPlaceOrder={handlePlaceOrder}
      />

      <Modal
        isOpen={ordersModalOpen}
        onClose={() => setOrdersModalOpen(false)}
        title="Your Orders"
        maxWidth="520px"
      >
        {loadingOrders ? (
          <LoadingSkeleton rows={3} message="Loading orders…" />
        ) : ordersError ? (
          <Alert
            type="error"
            message={ordersError.message}
            traceId={ordersError.traceId}
            actionLabel="Retry"
            onAction={handleOpenOrders}
          />
        ) : orders.length === 0 ? (
          <EmptyState
            title="No orders placed yet"
            message="Items you order will appear here."
            icon="🧾"
          />
        ) : (
          <div className="vn-orders-history">
            {orders.map((ord) => (
              <article key={ord.orderId} className="vn-order-history-card">
                <div className="vn-order-status-row">
                  <strong>{ord.orderNumber}</strong>
                  <StatusBadge status={ord.status} labelOverride="Order received" />
                </div>
                <ul className="vn-order-items-list">
                  {ord.items.map((item) => (
                    <li key={item.id} className="vn-order-item-row">
                      <span>
                        {item.quantity} × {item.nameSnapshot}
                      </span>
                      <span>{formatInrFromPaise(item.unitPricePaise * item.quantity)}</span>
                    </li>
                  ))}
                </ul>
                <div className="vn-order-total-row">
                  <span>Total</span>
                  <strong>{formatInrFromPaise(ord.totalPaise)}</strong>
                </div>
              </article>
            ))}
          </div>
        )}
      </Modal>

      <EndSessionDialog
        isOpen={endDialogOpen}
        variant={getEndSessionVariant()}
        isBusy={endingSession}
        onCancel={() => setEndDialogOpen(false)}
        onConfirm={handleConfirmEndSession}
      />

      {session && (
        <AiAssistantSheet
          isOpen={aiChatOpen}
          onClose={() => setAiChatOpen(false)}
          venueId={session.venueId}
          scope="MENU"
        />
      )}
    </>
  );
}
