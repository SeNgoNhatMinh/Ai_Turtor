import { act, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import AssessmentShield from '../../src/features/security/AssessmentShield';
import ContentGuard from '../../src/features/security/ContentGuard';
import {
  dockedPanelState,
  isBlockedShortcut,
  resolveGuardFlag,
} from '../../src/features/security/guardRules';

const WINDOW = { outerWidth: 1440, outerHeight: 900, innerWidth: 1440, innerHeight: 780, ratio: 2 };

const SIZE_KEYS = ['outerWidth', 'outerHeight', 'innerWidth', 'innerHeight'];
const savedSizes = SIZE_KEYS.map((key) => [key, Object.getOwnPropertyDescriptor(window, key)]);

function setWindowSize(size) {
  for (const [key, value] of Object.entries(size)) {
    Object.defineProperty(window, key, { configurable: true, writable: true, value });
  }
}

function restoreWindowSize() {
  for (const [key, descriptor] of savedSizes) {
    if (descriptor) Object.defineProperty(window, key, descriptor);
    else delete window[key];
  }
}

describe('content guard rules', () => {
  it('blocks the DevTools, view-source and save shortcuts only', () => {
    expect(isBlockedShortcut({ key: 'F12' })).toBe(true);
    expect(isBlockedShortcut({ key: 'I', code: 'KeyI', ctrlKey: true, shiftKey: true })).toBe(true);
    expect(isBlockedShortcut({ key: 'J', code: 'KeyJ', ctrlKey: true, shiftKey: true })).toBe(true);
    // macOS: Option turns the letter into another character; the physical key still counts.
    expect(isBlockedShortcut({ key: 'ˆ', code: 'KeyI', metaKey: true, altKey: true })).toBe(true);
    expect(isBlockedShortcut({ key: 'u', code: 'KeyU', ctrlKey: true })).toBe(true);
    expect(isBlockedShortcut({ key: 's', code: 'KeyS', metaKey: true })).toBe(true);

    expect(isBlockedShortcut({ key: 'c', code: 'KeyC', ctrlKey: true })).toBe(false);
    expect(isBlockedShortcut({ key: 'v', code: 'KeyV', metaKey: true })).toBe(false);
    expect(isBlockedShortcut({ key: 'i', code: 'KeyI' })).toBe(false);
    expect(isBlockedShortcut({ key: 'Enter', code: 'Enter', shiftKey: true })).toBe(false);
  });

  it('sees a docked panel but never mistakes zoom or a resized window for one', () => {
    const panel = dockedPanelState(WINDOW, { ...WINDOW, innerWidth: 1040 });
    expect(panel.docked).toBe(true);
    expect(dockedPanelState(panel.baseline, WINDOW).docked).toBe(false);

    const zoomed = dockedPanelState(WINDOW, { ...WINDOW, innerWidth: 1152, innerHeight: 624, ratio: 2.5 });
    expect(zoomed.docked).toBe(false);
    expect(zoomed.baseline.ratio).toBe(2.5);

    const resized = dockedPanelState(WINDOW, { ...WINDOW, outerWidth: 1000, innerWidth: 1000 });
    expect(resized.docked).toBe(false);

    const bottom = { ...WINDOW, innerHeight: 500 };
    expect(dockedPanelState(WINDOW, bottom).docked).toBe(true);
    // Touch screens: the on-screen keyboard shrinks the page, so height does not count.
    expect(dockedPanelState(WINDOW, bottom, { checkHeight: false }).docked).toBe(false);
  });

  it('sees a panel that was already open when the page loaded, at any zoom', () => {
    const atLoad = (size, options) => dockedPanelState(size, size, options).docked;

    // A 380 px Gemini side panel open before the reload, at 100%, 125% and 80% zoom.
    for (const zoom of [1, 1.25, 0.8]) {
      expect(atLoad({ ...WINDOW, innerWidth: 1060 / zoom, innerHeight: 780 / zoom, ratio: 2 * zoom })).toBe(true);
    }
    // No panel: zoom alone never looks like one.
    for (const zoom of [0.5, 0.8, 1, 1.1, 1.25, 1.5, 2, 3]) {
      expect(atLoad({ ...WINDOW, innerWidth: 1440 / zoom, innerHeight: 780 / zoom, ratio: 2 * zoom })).toBe(false);
    }
    // DevTools docked at the bottom before the reload; not checked on touch screens.
    expect(atLoad({ ...WINDOW, innerHeight: 480 })).toBe(true);
    expect(atLoad({ ...WINDOW, innerHeight: 480 }, { checkHeight: false })).toBe(false);
    // Bookmarks and info bars make the top taller, which is not a panel.
    expect(atLoad({ ...WINDOW, innerHeight: 680 })).toBe(false);
  });

  it('is on in production unless switched off', () => {
    expect(resolveGuardFlag(undefined, true)).toBe(true);
    expect(resolveGuardFlag('off', true)).toBe(false);
    expect(resolveGuardFlag('on', false)).toBe(true);
    expect(resolveGuardFlag('', false)).toBe(false);
  });
});

describe('ContentGuard and AssessmentShield', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    restoreWindowSize();
  });

  it('keeps the page out of the DOM when it loads next to a docked panel', () => {
    vi.spyOn(document, 'hasFocus').mockReturnValue(true);
    setWindowSize({ outerWidth: 1440, outerHeight: 900, innerWidth: 1060, innerHeight: 780 });

    render(<ContentGuard active><p>Câu hỏi bí mật</p></ContentGuard>);

    expect(screen.getByRole('alertdialog')).toHaveTextContent('Trang học đang tạm khóa');
    expect(screen.queryByText('Câu hỏi bí mật')).toBeNull();

    setWindowSize({ innerWidth: 1440 });
    act(() => {
      window.dispatchEvent(new Event('resize'));
    });

    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(screen.getByText('Câu hỏi bí mật')).toBeInTheDocument();
  });

  it('swallows F12 for a guarded student and leaves other keys alone', () => {
    render(<ContentGuard active><p>Bài học</p></ContentGuard>);

    const f12 = new KeyboardEvent('keydown', { key: 'F12', bubbles: true, cancelable: true });
    window.dispatchEvent(f12);
    const enter = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true });
    window.dispatchEvent(enter);

    expect(f12.defaultPrevented).toBe(true);
    expect(enter.defaultPrevented).toBe(false);
  });

  it('does nothing for staff accounts', () => {
    render(
      <ContentGuard active={false}>
        <AssessmentShield label="câu hỏi kiểm tra"><p>Câu hỏi 1</p></AssessmentShield>
      </ContentGuard>,
    );
    const f12 = new KeyboardEvent('keydown', { key: 'F12', bubbles: true, cancelable: true });
    window.dispatchEvent(f12);

    expect(f12.defaultPrevented).toBe(false);
    expect(screen.getByText('Câu hỏi 1')).toBeInTheDocument();
    expect(document.querySelector('.assessment-shield')).toBeNull();
  });

  it('hides the quiz while the page is unfocused and keeps it mounted', () => {
    let focused = true;
    vi.spyOn(document, 'hasFocus').mockImplementation(() => focused);
    render(
      <ContentGuard active>
        <AssessmentShield label="câu hỏi kiểm tra">
          <label>Đáp án<input defaultValue="đang gõ dở" /></label>
        </AssessmentShield>
      </ContentGuard>,
    );
    expect(screen.queryByRole('status')).toBeNull();

    focused = false;
    act(() => {
      window.dispatchEvent(new Event('blur'));
    });

    expect(screen.getByRole('status')).toHaveTextContent('Đã tạm ẩn câu hỏi kiểm tra');
    const content = document.querySelector('.assessment-shield__content');
    expect(content).toHaveAttribute('aria-hidden', 'true');
    expect(screen.getByDisplayValue('đang gõ dở')).toBeInTheDocument();

    focused = true;
    act(() => {
      window.dispatchEvent(new Event('focus'));
    });

    expect(screen.queryByRole('status')).toBeNull();
    expect(content).not.toHaveAttribute('aria-hidden');
  });

  it('blocks copying the questions', () => {
    vi.spyOn(document, 'hasFocus').mockReturnValue(true);
    render(
      <ContentGuard active>
        <AssessmentShield><p>Câu hỏi bí mật</p></AssessmentShield>
      </ContentGuard>,
    );

    const copy = fireEvent.copy(screen.getByText('Câu hỏi bí mật'));

    expect(copy).toBe(false);
  });
});
