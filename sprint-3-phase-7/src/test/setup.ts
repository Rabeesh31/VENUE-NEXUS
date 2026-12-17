import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach, vi } from "vitest";

// Stub canvas getContext so axe-core's icon-ligature check does not emit jsdom warnings
Object.defineProperty(HTMLCanvasElement.prototype, "getContext", {
  value: vi.fn(() => null)
});

function createMemoryStorage(): Storage {
  let store: Record<string, string> = {};
  return {
    get length() {
      return Object.keys(store).length;
    },
    clear() {
      store = {};
    },
    getItem(key: string) {
      return Object.prototype.hasOwnProperty.call(store, key) ? store[key] : null;
    },
    key(index: number) {
      return Object.keys(store)[index] ?? null;
    },
    removeItem(key: string) {
      delete store[key];
    },
    setItem(key: string, value: string) {
      store[key] = String(value);
    }
  };
}

// Node 25+ exposes a partial global localStorage without --localstorage-file; ensure valid Storage in jsdom.
if (typeof window !== "undefined") {
  if (!window.localStorage || typeof window.localStorage.length !== "number") {
    Object.defineProperty(window, "localStorage", {
      value: createMemoryStorage(),
      configurable: true
    });
  }
  if (!window.sessionStorage || typeof window.sessionStorage.length !== "number") {
    Object.defineProperty(window, "sessionStorage", {
      value: createMemoryStorage(),
      configurable: true
    });
  }
}

afterEach(() => {
  cleanup();
});
