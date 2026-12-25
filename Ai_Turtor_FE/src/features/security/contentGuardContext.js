import { createContext, useContext, useSyncExternalStore } from 'react';
import { isPageAway, subscribePageAway } from './guardRules';

export const ContentGuardContext = createContext({ active: false });

/** True for a student account while the content guard is switched on. */
export function useContentGuardActive() {
  return useContext(ContentGuardContext).active;
}

const subscribeNothing = () => () => {};

/** Whether the page is hidden or unfocused right now; always false when not enabled. */
export function usePageAway(enabled) {
  return useSyncExternalStore(
    enabled ? subscribePageAway : subscribeNothing,
    () => (enabled ? isPageAway() : false),
    () => false,
  );
}
