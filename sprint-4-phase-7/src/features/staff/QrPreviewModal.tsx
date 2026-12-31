import type { QrIssueResult, QrPrintSheetResult, VenueTableResource } from "../../types/domain";
import Modal from "../../components/shared/Modal";

interface QrPreviewModalProps {
  isOpen: boolean;
  onClose: () => void;
  resource: VenueTableResource | null;
  venueName: string;
  qrData: QrIssueResult | null;
  printSheet: QrPrintSheetResult | null;
}

/**
 * Displays either a one-time issued/reissued QR preview or an A4 print-sheet preview.
 * Raw QR tokens/URLs live strictly in React component memory and are never persisted or logged.
 */
export default function QrPreviewModal({
  isOpen,
  onClose,
  resource,
  venueName,
  qrData,
  printSheet
}: QrPreviewModalProps) {
  if (!isOpen || !resource) return null;

  const resourceCode = resource.code;
  const svgMarkup = printSheet?.qrSvg || qrData?.svg || "";

  function handlePrintA4() {
    window.print();
  }

  function handleDownloadA4Sheet() {
    if (!printSheet) return;
    const htmlDoc = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<title>QR Print Sheet - ${printSheet.tableName}</title>
<style>
  @page { size: A4 portrait; margin: 20mm; }
  body { font-family: Arial, sans-serif; display: flex; align-items: center; justify-content: center; min-height: 90vh; margin: 0; }
  .sheet { text-align: center; border: 2px solid #142c4e; border-radius: 16px; padding: 28mm 20mm; width: 140mm; }
  .venue { font-size: 18pt; color: #475569; margin: 0 0 8mm; }
  .table { font-size: 34pt; font-weight: 800; color: #142c4e; margin: 0 0 12mm; }
  .qr svg { width: 70mm; height: 70mm; }
  .cta { font-size: 16pt; font-weight: 600; color: #142c4e; margin-top: 10mm; }
</style>
</head>
<body>
  <main class="sheet">
    <p class="venue">${printSheet.venueName}</p>
    <h1 class="table">${printSheet.tableName}</h1>
    <div class="qr">${printSheet.qrSvg}</div>
    <p class="cta">Scan to order</p>
  </main>
</body>
</html>`;
    const blob = new Blob([htmlDoc], { type: "text/html" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `A4-QR-${resourceCode}.html`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  }

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={printSheet ? `A4 QR Print Sheet — ${resource.displayName}` : `QR Code — ${resource.displayName}`}
      maxWidth="480px"
    >
      <div className="vn-qr-dialog-content">
        <div className="vn-qr-print-card">
          <p className="vn-qr-venue-name">{printSheet?.venueName || venueName}</p>
          <h3 className="vn-qr-table-title">{printSheet?.tableName || resource.displayName}</h3>

          <div className="vn-qr-image-wrapper">
            {svgMarkup ? (
              <div
                className="vn-qr-svg-holder vn-qr-6cm"
                dangerouslySetInnerHTML={{ __html: svgMarkup }}
              />
            ) : (
              <div className="vn-qr-fallback">QR v{qrData?.qrVersion || resource.qrVersion}</div>
            )}
          </div>

          <p className="vn-qr-instruction">Scan to order</p>
        </div>

        <p className="vn-qr-security-note muted">
          {printSheet
            ? `Presigned A4 sheet link expires at ${new Date(printSheet.expiresAt).toLocaleTimeString()}. No token text is printed.`
            : "This QR code is held in component memory only and is cleared when you close this dialog."}
        </p>

        <div className="vn-qr-actions">
          {printSheet && (
            <button
              type="button"
              className="secondary-button vn-touch-target"
              onClick={handleDownloadA4Sheet}
            >
              Download A4 Sheet
            </button>
          )}
          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={handlePrintA4}
          >
            Print A4
          </button>
          <button
            type="button"
            className="primary-button vn-touch-target"
            onClick={onClose}
          >
            Done
          </button>
        </div>
      </div>
    </Modal>
  );
}
