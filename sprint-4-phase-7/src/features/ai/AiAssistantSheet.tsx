import { useState } from "react";
import { ApiClientError, askAiAssistant } from "../../services/apiClient";
import Modal from "../../components/shared/Modal";
import Alert from "../../components/shared/Alert";

interface AiAssistantSheetProps {
  isOpen: boolean;
  onClose: () => void;
  venueId: string;
  scope: "MENU" | "SERVICES";
}

interface ChatMessage {
  id: string;
  sender: "user" | "assistant";
  text: string;
  refused?: boolean;
}

const MENU_PROMPTS = [
  "What coffee or drinks do you have?",
  "What vegetarian options are available?"
];

const SERVICE_PROMPTS = [
  "Can I request extra towels?",
  "How fast is room service?",
  "What amenities are available?"
];

export default function AiAssistantSheet({
  isOpen,
  onClose,
  venueId,
  scope
}: AiAssistantSheetProps) {
  const [question, setQuestion] = useState("");
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const title = scope === "SERVICES" ? "Ask about our services" : "Menu assistant";
  const prompts = scope === "SERVICES" ? SERVICE_PROMPTS : MENU_PROMPTS;

  async function handleAsk(text: string) {
    const trimmed = text.trim();
    if (!trimmed || loading) return;

    setError("");
    setQuestion("");
    setMessages((prev) => [
      ...prev,
      { id: `u-${Date.now()}`, sender: "user", text: trimmed }
    ]);
    setLoading(true);

    try {
      const res = await askAiAssistant(venueId, scope, trimmed);
      setMessages((prev) => [
        ...prev,
        {
          id: `a-${Date.now()}`,
          sender: "assistant",
          text: res.answer,
          refused: res.refused
        }
      ]);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError(err.errorData.message);
      } else {
        setError(
          scope === "SERVICES"
            ? "I couldn't find that. Please ask reception."
            : "The assistant is temporarily unavailable."
        );
      }
    } finally {
      setLoading(false);
    }
  }

  return (
    <Modal isOpen={isOpen} onClose={onClose} title={title} maxWidth="480px">
      <div className="vn-stack">
        <div className="vn-ai-banner">
          <span className="vn-ai-label">AI-generated</span>
          <span className="muted">
            Answers come only from this venue&apos;s {scope === "SERVICES" ? "service catalogue" : "menu"}.
          </span>
        </div>

        <div className="vn-chip-group" role="group" aria-label="Example questions">
          {prompts.map((p) => (
            <button
              key={p}
              type="button"
              className="secondary-button vn-touch-target vn-prompt-chip"
              onClick={() => handleAsk(p)}
              disabled={loading}
            >
              {p}
            </button>
          ))}
        </div>

        {error && <Alert type="error" message={error} onDismiss={() => setError("")} />}

        <div
          className="vn-chat-log"
          role="log"
          aria-live="polite"
          aria-label="Assistant conversation"
        >
          {messages.length === 0 ? (
            <p className="muted">Ask a question about {scope === "SERVICES" ? "our hotel services" : "our menu"}.</p>
          ) : (
            messages.map((m) => (
              <div
                key={m.id}
                className={`vn-chat-bubble ${m.sender === "user" ? "is-user" : "is-assistant"}`}
              >
                {m.sender === "assistant" && (
                  <span className="vn-ai-label vn-ai-label-inline">AI-generated</span>
                )}
                <p>{m.text}</p>
              </div>
            ))
          )}
          {loading && <p className="muted">Thinking…</p>}
        </div>

        <form
          className="vn-chat-form"
          onSubmit={(e) => {
            e.preventDefault();
            handleAsk(question);
          }}
        >
          <label htmlFor="ai-assistant-input" className="vn-sr-only">
            Your question
          </label>
          <input
            id="ai-assistant-input"
            type="text"
            className="vn-touch-target"
            placeholder={
              scope === "SERVICES"
                ? "Ask about housekeeping, amenities…"
                : "Ask about dishes or drinks…"
            }
            value={question}
            maxLength={240}
            onChange={(e) => setQuestion(e.target.value)}
            disabled={loading}
          />
          <button
            type="submit"
            className="primary-button vn-touch-target"
            disabled={loading || !question.trim()}
          >
            Ask
          </button>
        </form>
      </div>
    </Modal>
  );
}
