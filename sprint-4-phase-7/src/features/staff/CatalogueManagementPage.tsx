import { useCallback, useEffect, useMemo, useState } from "react";
import type { MenuItem } from "../../types/domain";
import {
  ApiClientError,
  createMenuItem,
  getStaffCatalogue,
  getStaffStock,
  toggleMenuItemAvailability,
  updateMenuItem,
  updateStaffStock
} from "../../services/apiClient";
import { formatInrFromPaise, parseRupeesToPaise } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface CatalogueManagementPageProps {
  venueId: string;
  venueName: string;
}

const CATEGORIES = ["South Indian", "Starters", "Mains", "Beverages", "Desserts"];
const DEPARTMENTS = ["KITCHEN", "BAR", "FLOOR_SERVICE"];
const DIETARY_TAG_OPTIONS = ["Veg", "Vegan", "Gluten-Free", "Spicy", "High-Protein", "Jain"];

interface FormErrors {
  name?: string;
  price?: string;
  category?: string;
  department?: string;
  sortOrder?: string;
  stockCount?: string;
}

export default function CatalogueManagementPage({
  venueId,
  venueName
}: CatalogueManagementPageProps) {
  const [items, setItems] = useState<MenuItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");
  const [searchQuery, setSearchQuery] = useState("");
  const [togglingId, setTogglingId] = useState<string | null>(null);

  // Form Modal State
  const [modalOpen, setModalOpen] = useState(false);
  const [editingItem, setEditingItem] = useState<MenuItem | null>(null);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [priceRupees, setPriceRupees] = useState("");
  const [category, setCategory] = useState(CATEGORIES[0]);
  const [department, setDepartment] = useState(DEPARTMENTS[0]);
  const [dietaryTags, setDietaryTags] = useState<string[]>([]);
  const [available, setAvailable] = useState(true);
  const [sortOrder, setSortOrder] = useState("1");
  const [stockByItem, setStockByItem] = useState<Record<string, number | null>>({});
  const [stockCountInput, setStockCountInput] = useState("");
  const [fieldErrors, setFieldErrors] = useState<FormErrors>({});
  const [submitError, setSubmitError] = useState("");
  const [submitting, setSubmitting] = useState(false);

  const loadCatalogue = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [list, stockList] = await Promise.all([
        getStaffCatalogue(venueId),
        getStaffStock(venueId).catch(() => [])
      ]);
      setItems(list);
      const stockMap: Record<string, number | null> = {};
      for (const s of stockList) {
        stockMap[s.menuItemId] = s.quantity;
      }
      setStockByItem(stockMap);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Unable to load catalogue." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId]);

  useEffect(() => {
    loadCatalogue();
  }, [loadCatalogue]);

  const filteredItems = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return items;
    return items.filter(
      (i) =>
        i.name.toLowerCase().includes(q) ||
        i.category.toLowerCase().includes(q) ||
        i.department.toLowerCase().includes(q) ||
        i.dietaryTags.some((t) => t.toLowerCase().includes(q))
    );
  }, [items, searchQuery]);

  function openCreateModal() {
    setEditingItem(null);
    setName("");
    setDescription("");
    setPriceRupees("");
    setCategory(CATEGORIES[0]);
    setDepartment(DEPARTMENTS[0]);
    setDietaryTags([]);
    setAvailable(true);
    setSortOrder(String(items.length + 1));
    setStockCountInput("");
    setFieldErrors({});
    setSubmitError("");
    setModalOpen(true);
  }

  function openEditModal(item: MenuItem) {
    setEditingItem(item);
    setName(item.name);
    setDescription(item.description);
    setPriceRupees((item.pricePaise / 100).toFixed(2));
    setCategory(item.category);
    setDepartment(item.department);
    setDietaryTags(item.dietaryTags);
    setAvailable(item.available);
    setSortOrder(String(item.sortOrder));
    const currentStock = stockByItem[item.id];
    setStockCountInput(currentStock === null || currentStock === undefined ? "" : String(currentStock));
    setFieldErrors({});
    setSubmitError("");
    setModalOpen(true);
  }

  function toggleTag(tag: string) {
    setDietaryTags((prev) =>
      prev.includes(tag) ? prev.filter((t) => t !== tag) : [...prev, tag]
    );
  }

  function validateForm(): FormErrors {
    const errs: FormErrors = {};
    if (!name.trim()) errs.name = "Item name is required.";
    else if (name.trim().length > 120) errs.name = "Name must be 120 characters or fewer.";

    const paise = parseRupeesToPaise(priceRupees);
    if (paise === null) {
      errs.price = "Enter a valid price in ₹ with up to two decimal places (e.g. 180.00).";
    }

    if (!category.trim()) errs.category = "Category is required.";
    if (!department.trim()) errs.department = "Department is required.";

    const sortNum = Number(sortOrder);
    if (!Number.isInteger(sortNum) || sortNum < 0) {
      errs.sortOrder = "Sort order must be a whole number (0 or greater).";
    }

    const trimmedStock = stockCountInput.trim();
    if (trimmedStock !== "") {
      if (!/^\d+$/.test(trimmedStock) || Number(trimmedStock) < 0) {
        errs.stockCount = "Stock count must be 0 or greater, or leave empty for unlimited.";
      }
    }

    return errs;
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    const errs = validateForm();
    setFieldErrors(errs);
    if (Object.keys(errs).length > 0) return;

    const pricePaise = parseRupeesToPaise(priceRupees) ?? 0;
    setSubmitting(true);
    setSubmitError("");

    const payload = {
      venueId,
      name: name.trim(),
      description: description.trim(),
      pricePaise,
      category: category.trim(),
      department: department.trim(),
      dietaryTags,
      available,
      sortOrder: Number(sortOrder)
    };

    try {
      const parsedStock = stockCountInput.trim() === "" ? null : Number(stockCountInput.trim());
      if (editingItem) {
        const updated = await updateMenuItem(editingItem.id, payload);
        await updateStaffStock(updated.id, parsedStock).catch(() => {});
        setStockByItem((prev) => ({ ...prev, [updated.id]: parsedStock }));
        setItems((prev) => prev.map((i) => (i.id === updated.id ? updated : i)));
        setSuccessMsg(`"${updated.name}" updated.`);
      } else {
        const created = await createMenuItem(payload);
        await updateStaffStock(created.id, parsedStock).catch(() => {});
        setStockByItem((prev) => ({ ...prev, [created.id]: parsedStock }));
        setItems((prev) => [...prev, created].sort((a, b) => a.sortOrder - b.sortOrder));
        setSuccessMsg(`"${created.name}" added to the menu.`);
      }
      setModalOpen(false);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setSubmitError(err.errorData.message);
      } else {
        setSubmitError("Unable to save menu item.");
      }
    } finally {
      setSubmitting(false);
    }
  }

  async function handleQuickToggle(item: MenuItem) {
    setTogglingId(item.id);
    setError(null);
    try {
      const updated = await toggleMenuItemAvailability(item.id, !item.available);
      setItems((prev) => prev.map((i) => (i.id === item.id ? updated : i)));
      setSuccessMsg(
        `${updated.name} is now ${updated.available ? "available" : "unavailable"}.`
      );
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Could not update item availability." });
      }
    } finally {
      setTogglingId(null);
    }
  }

  if (error?.status === 403) {
    return <AccessDeniedState message={error.message} />;
  }

  return (
    <section className="vn-feature-container" aria-label="Catalogue management">
      <div className="vn-feature-header">
        <div>
          <h2>Catalogue Management</h2>
          <p className="muted">
            Manage menu items, pricing, dietary tags, and live availability for{" "}
            <strong>{venueName}</strong>.
          </p>
        </div>
        <button
          type="button"
          className="primary-button vn-touch-target"
          onClick={openCreateModal}
        >
          + Add Menu Item
        </button>
      </div>

      {successMsg && (
        <Alert type="success" message={successMsg} onDismiss={() => setSuccessMsg("")} />
      )}
      {error && (
        <Alert
          type="error"
          message={error.message}
          traceId={error.traceId}
          actionLabel="Retry"
          onAction={loadCatalogue}
          onDismiss={() => setError(null)}
        />
      )}

      <div className="vn-menu-search-bar">
        <label htmlFor="catalogue-search" className="vn-sr-only">
          Search catalogue items
        </label>
        <input
          id="catalogue-search"
          type="search"
          className="vn-search-input vn-touch-target"
          placeholder="Search by item name, category, department, or tag…"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
        />
        {searchQuery && (
          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={() => setSearchQuery("")}
          >
            Clear
          </button>
        )}
      </div>

      {loading ? (
        <LoadingSkeleton rows={5} message="Loading catalogue…" />
      ) : items.length === 0 ? (
        <EmptyState
          title="No menu items yet"
          message="Create your first menu item to make it available for customers."
          actionLabel="+ Add Menu Item"
          onAction={openCreateModal}
          icon="🍽"
        />
      ) : filteredItems.length === 0 ? (
        <EmptyState
          title="No items match your search."
          message="Try another search term or clear your filter."
          actionLabel="Clear search"
          onAction={() => setSearchQuery("")}
          icon="🔍"
        />
      ) : (
        <div className="vn-table-wrapper">
          <table className="vn-table" aria-label="Menu catalogue items">
            <thead>
              <tr>
                <th scope="col">Order</th>
                <th scope="col">Item</th>
                <th scope="col">Category</th>
                <th scope="col">Department</th>
                <th scope="col">Price</th>
                <th scope="col">Stock</th>
                <th scope="col">Available</th>
                <th scope="col">Actions</th>
              </tr>
            </thead>
            <tbody>
              {filteredItems.map((item) => (
                <tr key={item.id}>
                  <td className="muted">#{item.sortOrder}</td>
                  <td>
                    <strong>{item.name}</strong>
                    {item.dietaryTags.length > 0 && (
                      <div className="vn-tag-list">
                        {item.dietaryTags.map((tag) => (
                          <span key={tag} className="vn-pill">
                            {tag}
                          </span>
                        ))}
                      </div>
                    )}
                  </td>
                  <td>{item.category}</td>
                  <td>
                    <span className="vn-pill vn-pill-dept">{item.department}</span>
                  </td>
                  <td>{formatInrFromPaise(item.pricePaise)}</td>
                  <td>
                    {stockByItem[item.id] === 0 ? (
                      <span className="vn-badge vn-badge-danger">
                        <span className="vn-badge-icon" aria-hidden="true">✕</span>
                        <span className="vn-badge-text">Sold out</span>
                      </span>
                    ) : stockByItem[item.id] !== undefined && stockByItem[item.id] !== null ? (
                      <span>{stockByItem[item.id]} left</span>
                    ) : (
                      <span className="muted">Unlimited</span>
                    )}
                  </td>
                  <td>
                    <button
                      type="button"
                      role="switch"
                      aria-checked={item.available}
                      aria-label={`Toggle availability for ${item.name}`}
                      className={`vn-switch vn-touch-target ${item.available ? "on" : "off"}`}
                      disabled={togglingId === item.id}
                      onClick={() => handleQuickToggle(item)}
                    >
                      <span className="vn-switch-thumb" aria-hidden="true" />
                      <span>{item.available ? "Available" : "Unavailable"}</span>
                    </button>
                  </td>
                  <td>
                    <button
                      type="button"
                      className="secondary-button vn-touch-target"
                      onClick={() => openEditModal(item)}
                    >
                      Edit
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <Modal
        isOpen={modalOpen}
        onClose={() => !submitting && setModalOpen(false)}
        title={editingItem ? `Edit ${editingItem.name}` : "Add Menu Item"}
        maxWidth="580px"
      >
        <form onSubmit={handleSubmit} className="vn-form" noValidate>
          {submitError && <Alert type="error" message={submitError} />}

          <div className="vn-form-group">
            <label htmlFor="cat-name">
              Item Name <span className="vn-required">*</span>
            </label>
            <input
              id="cat-name"
              type="text"
              className="vn-touch-target"
              value={name}
              onChange={(e) => setName(e.target.value)}
              aria-invalid={Boolean(fieldErrors.name)}
              aria-describedby={fieldErrors.name ? "cat-name-err" : undefined}
              placeholder="e.g. Masala Dosa"
            />
            {fieldErrors.name && (
              <span id="cat-name-err" className="inline-error" role="alert">
                {fieldErrors.name}
              </span>
            )}
          </div>

          <div className="vn-form-group">
            <label htmlFor="cat-desc">Description</label>
            <textarea
              id="cat-desc"
              rows={2}
              maxLength={500}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Short description shown on the menu card"
            />
          </div>

          <div className="vn-form-row">
            <div className="vn-form-group">
              <label htmlFor="cat-price">
                Price (₹) <span className="vn-required">*</span>
              </label>
              <input
                id="cat-price"
                type="text"
                inputMode="decimal"
                className="vn-touch-target"
                value={priceRupees}
                onChange={(e) => setPriceRupees(e.target.value)}
                aria-invalid={Boolean(fieldErrors.price)}
                aria-describedby={fieldErrors.price ? "cat-price-err" : undefined}
                placeholder="e.g. 180.00"
              />
              {fieldErrors.price && (
                <span id="cat-price-err" className="inline-error" role="alert">
                  {fieldErrors.price}
                </span>
              )}
            </div>

            <div className="vn-form-group">
              <label htmlFor="cat-sort">Sort Order</label>
              <input
                id="cat-sort"
                type="number"
                min={0}
                className="vn-touch-target"
                value={sortOrder}
                onChange={(e) => setSortOrder(e.target.value)}
                aria-invalid={Boolean(fieldErrors.sortOrder)}
                aria-describedby={fieldErrors.sortOrder ? "cat-sort-err" : undefined}
              />
              {fieldErrors.sortOrder && (
                <span id="cat-sort-err" className="inline-error" role="alert">
                  {fieldErrors.sortOrder}
                </span>
              )}
            </div>
          </div>

          <div className="vn-form-group">
            <label htmlFor="cat-stock">Stock count (optional)</label>
            <input
              id="cat-stock"
              type="number"
              min={0}
              className="vn-touch-target"
              value={stockCountInput}
              onChange={(e) => setStockCountInput(e.target.value)}
              placeholder="Unlimited"
              aria-invalid={Boolean(fieldErrors.stockCount)}
              aria-describedby={fieldErrors.stockCount ? "cat-stock-err" : "cat-stock-help"}
            />
            <span id="cat-stock-help" className="muted">
              Leave empty for unlimited.
            </span>
            {fieldErrors.stockCount && (
              <span id="cat-stock-err" className="inline-error" role="alert">
                {fieldErrors.stockCount}
              </span>
            )}
          </div>

          <div className="vn-form-row">
            <div className="vn-form-group">
              <label htmlFor="cat-category">
                Category <span className="vn-required">*</span>
              </label>
              <select
                id="cat-category"
                className="vn-touch-target"
                value={category}
                onChange={(e) => setCategory(e.target.value)}
                aria-invalid={Boolean(fieldErrors.category)}
              >
                {CATEGORIES.map((c) => (
                  <option key={c} value={c}>
                    {c}
                  </option>
                ))}
              </select>
            </div>

            <div className="vn-form-group">
              <label htmlFor="cat-dept">
                Department <span className="vn-required">*</span>
              </label>
              <select
                id="cat-dept"
                className="vn-touch-target"
                value={department}
                onChange={(e) => setDepartment(e.target.value)}
                aria-invalid={Boolean(fieldErrors.department)}
              >
                {DEPARTMENTS.map((d) => (
                  <option key={d} value={d}>
                    {d}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <fieldset className="vn-fieldset">
            <legend>Dietary Tags</legend>
            <div className="vn-tags-checkbox-grid">
              {DIETARY_TAG_OPTIONS.map((tag) => {
                const checked = dietaryTags.includes(tag);
                return (
                  <label key={tag} className="vn-toggle-chip vn-touch-target">
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={() => toggleTag(tag)}
                    />
                    <span>{tag}</span>
                  </label>
                );
              })}
            </div>
          </fieldset>

          <label className="vn-toggle-chip vn-touch-target">
            <input
              type="checkbox"
              checked={available}
              onChange={(e) => setAvailable(e.target.checked)}
            />
            <span>Available on customer menu</span>
          </label>

          <div className="vn-form-actions">
            <button
              type="button"
              className="secondary-button vn-touch-target"
              onClick={() => setModalOpen(false)}
              disabled={submitting}
            >
              Cancel
            </button>
            <button
              type="submit"
              className="primary-button vn-touch-target"
              disabled={submitting}
            >
              {submitting ? "Saving…" : editingItem ? "Save Changes" : "Create Item"}
            </button>
          </div>
        </form>
      </Modal>
    </section>
  );
}
