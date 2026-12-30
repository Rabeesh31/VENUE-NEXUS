import type { MenuItem } from "../../types/domain";
import { formatInrFromPaise } from "../../utils/format";

interface SuggestedForYouSlotProps {
  items: MenuItem[];
  addingItemId: string | null;
  onAddToCart: (item: MenuItem) => void;
}

/**
 * UI/UX 5.1: Reserved "Suggested for you" slot (max 4 venue items).
 * Hidden automatically when flag is off, no matches, or service unavailable.
 */
export default function SuggestedForYouSlot({
  items,
  addingItemId,
  onAddToCart
}: SuggestedForYouSlotProps) {
  const visible = items.slice(0, 4);
  if (visible.length === 0) return null;

  return (
    <section className="vn-suggested-section" aria-label="Suggested for you">
      <div className="vn-suggested-header">
        <h2 className="vn-subheading">Suggested for you</h2>
        <span className="vn-ai-label">AI-generated</span>
      </div>
      <div className="vn-suggested-grid">
        {visible.map((item) => (
          <article key={item.id} className="vn-suggested-card">
            <div className="vn-suggested-info">
              <strong>{item.name}</strong>
              <span className="muted">{formatInrFromPaise(item.pricePaise)}</span>
            </div>
            <button
              type="button"
              className="primary-button vn-touch-target"
              disabled={!item.available || addingItemId === item.id}
              onClick={() => onAddToCart(item)}
              aria-label={`Add suggested item ${item.name}`}
            >
              {addingItemId === item.id ? "Adding…" : "Add"}
            </button>
          </article>
        ))}
      </div>
    </section>
  );
}
