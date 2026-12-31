import { useMemo, useState } from "react";

type Tab = "tracking" | "checkout" | "receipt";
type OrderStatus = "PLACED" | "ACCEPTED" | "PREPARING" | "READY";

const initialOrders = [
  { id: "VN-2601", table: "Table 04", items: "Paneer Wrap × 1, Lime Soda × 1", amount: 24800, status: "PREPARING" as OrderStatus, placed: "Today, 10:20 AM" },
  { id: "VN-2602", table: "Table 07", items: "Veg Burger × 2", amount: 31800, status: "ACCEPTED" as OrderStatus, placed: "Today, 10:32 AM" },
];

const money = (paise: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(paise / 100);

export default function Phase6Workspace() {
  const [tab, setTab] = useState<Tab>("tracking");
  const [orders, setOrders] = useState(initialOrders);
  const [paymentState, setPaymentState] = useState<"idle" | "paid" | "failed">("idle");
  const [selectedOrder, setSelectedOrder] = useState(initialOrders[0].id);
  const [lastUpdated, setLastUpdated] = useState(new Date().toLocaleTimeString());

  const currentOrder = orders.find((order) => order.id === selectedOrder) ?? orders[0];
  const subtotal = currentOrder.amount;
  const tax = Math.round(subtotal * 0.05);
  const total = useMemo(() => subtotal + tax, [subtotal, tax]);

  function refreshDemo() {
    setLastUpdated(new Date().toLocaleTimeString());
  }

  function cancelOrder(id: string) {
    setOrders((items) => items.filter((item) => item.id !== id));
  }

  function downloadReceipt() {
    const content = [
      "VENUE NEXUS — DEMO RECEIPT",
      `Order: ${currentOrder.id}`,
      `Table: ${currentOrder.table}`,
      `Items: ${currentOrder.items}`,
      `Subtotal: ${money(subtotal)}`,
      `Tax (5% demo): ${money(tax)}`,
      `Total: ${money(total)}`,
      `Payment: ${paymentState === "paid" ? "PAID (DEMO)" : "DEMO / NOT SETTLED"}`,
      "This is a demonstration receipt, not a tax invoice."
    ].join("\n");
    const url = URL.createObjectURL(new Blob([content], { type: "text/plain" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = `venue-nexus-${currentOrder.id}-receipt.txt`;
    link.click();
    URL.revokeObjectURL(url);
  }

  return (
    <main className="vn-phase6">
      <header className="vn-phase6-header">
        <div>
          <p className="vn-phase6-eyebrow">SPRINT 3 · PHASE 6</p>
          <h1>Orders, checkout &amp; receipts</h1>
          <p>Integrated demo workspace alongside the Phase 7 customer and staff portals.</p>
        </div>
        <span className="vn-phase6-demo">MOCK MODE</span>
      </header>

      <nav className="vn-phase6-tabs" aria-label="Phase 6 modules">
        <button className={tab === "tracking" ? "active" : ""} onClick={() => setTab("tracking")}>Order tracking</button>
        <button className={tab === "checkout" ? "active" : ""} onClick={() => setTab("checkout")}>Bill &amp; checkout</button>
        <button className={tab === "receipt" ? "active" : ""} onClick={() => setTab("receipt")}>Receipt</button>
      </nav>

      {tab === "tracking" && <section className="vn-phase6-panel">
        <div className="vn-phase6-row"><div><h2>Your orders</h2><p className="vn-phase6-muted">Demo refresh timestamp: {lastUpdated}</p></div><button className="vn-phase6-action" onClick={refreshDemo}>Refresh</button></div>
        {orders.length === 0 ? <p>No active demo orders. Your order list is read-only when a session ends.</p> : orders.map((order) => (
          <article className="vn-phase6-order" key={order.id}>
            <div className="vn-phase6-row"><strong>{order.id} · {order.table}</strong><span className="vn-phase6-status">{order.status}</span></div>
            <p>{order.items}</p><div className="vn-phase6-row"><span>{order.placed}</span><strong>{money(order.amount)}</strong></div>
            <div className="vn-phase6-progress"><span style={{ width: `${(["PLACED", "ACCEPTED", "PREPARING", "READY"].indexOf(order.status) + 1) * 25}%` }} /></div>
            <div className="vn-phase6-row"><button className="vn-phase6-link" onClick={() => { setSelectedOrder(order.id); setTab("checkout"); }}>View bill</button>
            {order.status === "PLACED" && <button className="vn-phase6-link danger" onClick={() => cancelOrder(order.id)}>Cancel order</button>}</div>
          </article>
        ))}
      </section>}

      {tab === "checkout" && <section className="vn-phase6-panel">
        <h2>Bill &amp; checkout</h2><p className="vn-phase6-muted">Select a demo order to view its server-style bill summary.</p>
        <label className="vn-phase6-label">Order<select value={selectedOrder} onChange={(e) => { setSelectedOrder(e.target.value); setPaymentState("idle"); }}><option value={initialOrders[0].id}>{initialOrders[0].id}</option><option value={initialOrders[1].id}>{initialOrders[1].id}</option></select></label>
        <div className="vn-phase6-total-line"><span>Items subtotal</span><strong>{money(subtotal)}</strong></div>
        <div className="vn-phase6-total-line"><span>Estimated tax (5% demo)</span><strong>{money(tax)}</strong></div>
        <div className="vn-phase6-total-line grand"><span>Total</span><strong>{money(total)}</strong></div>
        <p className="vn-phase6-notice">Demo checkout only. No card details, CVV or UPI PIN are collected. Connect a server-hosted checkout flow before production.</p>
        <div className="vn-phase6-row"><button className="vn-phase6-action" onClick={() => setPaymentState("paid")}>Simulate successful payment</button><button className="vn-phase6-secondary" onClick={() => setPaymentState("failed")}>Simulate failure</button></div>
        {paymentState !== "idle" && <p className={paymentState === "paid" ? "vn-phase6-success" : "vn-phase6-error"} role="status">{paymentState === "paid" ? "Payment successful (demo). Thank you!" : "Payment failed (demo). No money was collected."}</p>}
      </section>}

      {tab === "receipt" && <section className="vn-phase6-panel">
        <h2>Receipt details</h2><p className="vn-phase6-muted">Read-only demo receipt for {currentOrder.id}.</p>
        <div className="vn-phase6-receipt"><h3>VENUE NEXUS</h3><p>{currentOrder.table} · {currentOrder.id}</p><p>{currentOrder.items}</p><hr/><div className="vn-phase6-total-line"><span>Subtotal</span><strong>{money(subtotal)}</strong></div><div className="vn-phase6-total-line"><span>Tax</span><strong>{money(tax)}</strong></div><div className="vn-phase6-total-line grand"><span>Total</span><strong>{money(total)}</strong></div><p>Payment: {paymentState === "paid" ? "PAID (DEMO)" : "NOT SETTLED"}</p></div>
        <button className="vn-phase6-action" onClick={downloadReceipt}>Download demo receipt</button>
        <p className="vn-phase6-muted">Production integration must issue short-lived, read-only receipt links (15-minute expiry per the Phase 6 guide).</p>
      </section>}
      <footer className="vn-phase6-footer">Phase 6 customer-facing modules are mock-mode demonstrations. Live payment processing and server-side verification are not included.</footer>
    </main>
  );
}
