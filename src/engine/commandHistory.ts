/**
 * Command-pattern undo/redo history for immutable document state snapshots.
 * Supports unlimited session history (bounded safely by maxEntries) and dirty tracking.
 */
export interface HistoryState<T> {
  past: T[];
  present: T;
  future: T[];
  savedSnapshot: T;
}

export function createHistory<T>(initial: T): HistoryState<T> {
  return {
    past: [],
    present: initial,
    future: [],
    savedSnapshot: initial,
  };
}

export function pushHistory<T>(
  state: HistoryState<T>,
  next: T,
  maxEntries = 100
): HistoryState<T> {
  const nextPast = [...state.past, state.present];
  if (nextPast.length > maxEntries) {
    nextPast.shift();
  }
  return {
    ...state,
    past: nextPast,
    present: next,
    future: [],
  };
}

export function undoHistory<T>(state: HistoryState<T>): HistoryState<T> {
  if (state.past.length === 0) return state;
  const previous = state.past[state.past.length - 1];
  return {
    ...state,
    past: state.past.slice(0, -1),
    present: previous,
    future: [state.present, ...state.future],
  };
}

export function redoHistory<T>(state: HistoryState<T>): HistoryState<T> {
  if (state.future.length === 0) return state;
  const next = state.future[0];
  return {
    ...state,
    past: [...state.past, state.present],
    present: next,
    future: state.future.slice(1),
  };
}

export function markHistorySaved<T>(state: HistoryState<T>): HistoryState<T> {
  return {
    ...state,
    savedSnapshot: state.present,
  };
}

export function canUndo<T>(state: HistoryState<T>): boolean {
  return state.past.length > 0;
}

export function canRedo<T>(state: HistoryState<T>): boolean {
  return state.future.length > 0;
}

export function isHistoryDirty<T>(state: HistoryState<T>): boolean {
  return JSON.stringify(state.present) !== JSON.stringify(state.savedSnapshot);
}
