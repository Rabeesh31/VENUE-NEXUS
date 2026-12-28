import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from "react";
import type { MenuItem } from "../../types/domain";
import { formatInrFromPaise } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface MenuScreenProps {
  venueName: string;
  tableName: string;
  categories: string[];
  items: MenuItem[];
  suggestedItems: MenuItem[];
  cartCount: number;
  cartTotalPaise: number;
  loading: boolean;
  error: { status?: number; message: string; traceId?: string } | null;
  addingItemId: string | null;
  onRetry: () => void;
  onAddToCart: (item: MenuItem) => void;
  onOpenCart: () => void;
  onOpenOrders: () => void;
  onRequestEndSession: () => void;
  hasPlacedOrders: boolean;
}

export default function MenuScreen({
  venueName,
  tableName,
  categories,
  items,
  suggestedItems,
  cartCount,
  cartTotalPaise,
  loading,
  error,
  addingItemId,
  onRetry,
  onAddToCart,
  onOpenCart,
  onOpenOrders,
  onRequestEndSession,
  hasPlacedOrders
}: MenuScreenProps) {
  const [selectedCategory, setSelectedCategory] = useState<string>("ALL");
  const [searchQuery, setSearchQuery] = useState<string>("");
  const chipRefs = useRef<Array<HTMLButtonElement | null>>([]);

  const allCategories = useMemo(() => ["ALL", ...categories], [categories]);

  useEffect(() => {
    if (selectedCategory !== "ALL" && !categories.includes(selectedCategory)) {
      setSelectedCategory("ALL");
    }
  }, [categories, selectedCategory]);

  const filteredItems = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return items.filter((item) => {
      const matchesCat = selectedCategory === "ALL" || item.category === selectedCategory;
      if (!matchesCat) return false;
      if (!q) return true;
      const inName = item.name.toLowerCase().includes(q);
      const inDesc = item.description.toLowerCase().includes(q);
      const inTags = item.dietaryTags.some((tag) => tag.toLowerCase().includes(q));
      return inName || inDesc || inTags;
    });
  }, [items, selectedCategory, searchQuery]);

  function handleChipKeyDown(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    if (event.key === "ArrowRight") {
      event.preventDefault();
      const next = (index + 1) % allCategories.length;
      setSelectedCategory(allCategories[next]);
      chipRefs.current[next]?.focus();
    } else if (event.key === "ArrowLeft") {
      event.preventDefault();
      const prev = (index - 1 + allCategories.length) % allCategories.length;
      setSelectedCategory(allCategories[prev]);
      chipRefs.current[prev]?.focus();
    }
  }

  return (
    <section className="vn-customer-shell" aria-label="Menu">
      <header className="vn-customer-header">
        <div className="vn-customer-title-group">
          <p className="eyebrow">{venueName}</p>
          <h1>{tableName}</h1>
        </div>
        <div className="vn-customer-header-actions">
          {hasPlacedOrders && (
            <button
              type="button"
              className="secondary-button vn-touch-target"
              onClick={onOpenOrders}
            >
              View orders
            </button>
          )}
          <button
            type="button"
            className="secondary-button vn-touch-target vn-cart-trigger"
            onClick={onOpenCart}
            aria-label={`Open cart (${cartCount} ${cartCount === 1 ? "item" : "items"})`}
          >
            <span aria-hidden="true">🛒</span>
            <span>Cart</span>
            <span className="vn-cart-count-pill" data-testid="header-cart-count">
              {cartCount}
            </span>
          </button>
          <button
            type="button"
            className="danger-outline-button vn-touch-target"
            onClick={onRequestEndSession}
          >
            End Session
          </button>
        </div>
      </header>

      {/* Reserved slot above the list for Suggested for you (Sprint 4) */}
      <section
        className="vn-suggested-slot"
        aria-label="Suggested for you"
        data-testid="suggested-for-you-slot"
      >
        <div className="vn-suggested-header">
          <span className="vn-suggested-label">Suggested for you</span>
          <span className="vn-pill">Coming soon</span>
        </div>
        {suggestedItems.length > 0 ? (
          <div className="vn-suggested-list">
            {suggestedItems.map((item) => (
              <span key={item.id} className="vn-pill">
                {item.name}
              </span>
            ))}
          </div>
        ) : (
          <p className="vn-suggested-placeholder muted">
            Personalised recommendations will appear here.
          </p>
        )}
      </section>

      {/* Search bar */}
      <div className="vn-menu-search-bar">
        <label htmlFor="menu-search" className="vn-sr-only">
          Search menu items by name or dietary tag
        </label>
        <input
          id="menu-search"
          type="search"
          className="vn-search-input vn-touch-target"
          placeholder="Search dishes or tags (e.g. Veg, Spicy, Dosa)…"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
        />
        {searchQuery && (
          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={() => setSearchQuery("")}
            aria-label="Clear search query"
          >
            Clear
          </button>
        )}
      </div>

      {/* Sticky category chips */}
      {!loading && categories.length > 0 && (
        <div
          className="vn-sticky-categories"
          role="toolbar"
          aria-label="Menu categories"
        >
          {allCategories.map((category, idx) => {
            const isSelected = selectedCategory === category;
            return (
              <button
                key={category}
                ref={(el) => {
                  chipRefs.current[idx] = el;
                }}
                type="button"
                aria-pressed={isSelected}
                tabIndex={isSelected ? 0 : -1}
                className={`vn-category-chip vn-touch-target ${isSelected ? "selected" : ""}`}
                onClick={() => setSelectedCategory(category)}
                onKeyDown={(e) => handleChipKeyDown(e, idx)}
              >
                {category === "ALL" ? "All items" : category}
              </button>
            );
          })}
        </div>
      )}

      {/* Main Content States */}
      {loading ? (
        <LoadingSkeleton rows={5} message="Loading menu…" />
      ) : error?.status === 403 || error?.status === 404 ? (
        <AccessDeniedState
          title="Menu unavailable"
          message={error.message || "You do not have access to this venue menu."}
        />
      ) : error ? (
        <Alert
          type="error"
          message={error.message}
          traceId={error.traceId}
          actionLabel="Retry"
          onAction={onRetry}
        />
      ) : items.length === 0 ? (
        <EmptyState
          title="Menu is empty"
          message="This venue has not published any menu items yet."
          icon="🍽"
        />
      ) : filteredItems.length === 0 ? (
        <EmptyState
          title="No items match your search."
          message="Try another dish name, dietary tag, or clear your search filter."
          actionLabel="Clear search"
          onAction={() => {
            setSearchQuery("");
            setSelectedCategory("ALL");
          }}
          icon="🔍"
        />
      ) : (
        <ul className="vn-menu-grid" aria-label="Menu items">
          {filteredItems.map((item) => {
            const isAdding = addingItemId === item.id;
            return (
              <li key={item.id} className="vn-menu-list-item">
                <article
                  className={`vn-menu-card ${!item.available ? "vn-menu-card-unavailable" : ""}`}
                >
                  <div className="vn-menu-card-body">
                    <div className="vn-menu-card-top">
                      <h2 className="vn-menu-item-title">{item.name}</h2>
                      <span className="vn-menu-item-price">
                        {formatInrFromPaise(item.pricePaise)}
                      </span>
                    </div>
                    <p className="vn-menu-item-desc muted">{item.description}</p>
                    {item.dietaryTags.length > 0 && (
                      <div className="vn-tag-list" aria-label="Dietary tags">
                        {item.dietaryTags.map((tag) => (
                          <span key={tag} className="vn-pill">
                            {tag}
                          </span>
                        ))}
                      </div>
                    )}
                  </div>

                  <div className="vn-menu-card-footer">
                    {item.available ? (
                      <button
                        type="button"
                        className="primary-button vn-touch-target vn-add-btn"
                        onClick={() => onAddToCart(item)}
                        disabled={isAdding}
                        aria-label={`Add ${item.name} to cart`}
                      >
                        {isAdding ? "Adding…" : "Add"}
                      </button>
                    ) : (
                      <button
                        type="button"
                        className="secondary-button vn-touch-target vn-add-btn"
                        disabled
                        aria-disabled="true"
                      >
                        Currently unavailable
                      </button>
                    )}
                  </div>
                </article>
              </li>
            );
          })}
        </ul>
      )}

      {/* Mobile bottom sticky cart summary */}
      {cartCount > 0 && (
        <div className="vn-mobile-cart-bar">
          <div>
            <strong>
              {cartCount} {cartCount === 1 ? "item" : "items"}
            </strong>
            <span className="muted"> · Total {formatInrFromPaise(cartTotalPaise)}</span>
          </div>
          <button
            type="button"
            className="primary-button vn-touch-target"
            onClick={onOpenCart}
          >
            View Cart
          </button>
        </div>
      )}
    </section>
  );
}
