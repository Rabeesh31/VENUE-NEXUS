import ConfirmDialog from "./ConfirmDialog";

export type EndSessionVariant = "empty_cart" | "items_in_cart" | "orders_unpaid";

interface EndSessionDialogProps {
  isOpen: boolean;
  variant: EndSessionVariant;
  isBusy?: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}

const DIALOG_COPY: Record<EndSessionVariant, string> = {
  empty_cart: "You will need to scan the QR code again to order.",
  items_in_cart: "The items in your cart will be removed.",
  orders_unpaid:
    "Your orders stay with the restaurant for billing, but you won't be able to order or pay here."
};

export default function EndSessionDialog({
  isOpen,
  variant,
  isBusy = false,
  onCancel,
  onConfirm
}: EndSessionDialogProps) {
  return (
    <ConfirmDialog
      isOpen={isOpen}
      onClose={onCancel}
      onConfirm={onConfirm}
      title="End your session?"
      message={DIALOG_COPY[variant]}
      confirmLabel="End session"
      cancelLabel="Keep browsing"
      variant="danger"
      isBusy={isBusy}
    />
  );
}
