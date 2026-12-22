import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach, vi } from "vitest";

// Stub canvas getContext so axe-core's icon-ligature check does not emit jsdom warnings
Object.defineProperty(HTMLCanvasElement.prototype, "getContext", {
  value: vi.fn(() => null)
});

afterEach(() => {
  cleanup();
});
