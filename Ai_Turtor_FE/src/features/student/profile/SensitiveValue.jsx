import { useState } from 'react';
import { Eye, EyeOff } from 'lucide-react';

/** Shows only the last 3 characters of a personal number until the reader asks for all of it. */
export default function SensitiveValue({ value, label }) {
  const [isShown, setIsShown] = useState(false);
  const text = String(value || '');
  if (!text) return '-';
  const masked = text.length > 3 ? '•'.repeat(text.length - 3) + text.slice(-3) : '•'.repeat(text.length);
  const Icon = isShown ? EyeOff : Eye;
  return (
    <span className="sensitive-value">
      {isShown ? text : masked}
      <button
        type="button"
        onClick={() => setIsShown((shown) => !shown)}
        aria-label={`${isShown ? 'Ẩn' : 'Hiện'} ${label}`}
        title={isShown ? 'Ẩn' : 'Hiện'}
      >
        <Icon size={15} aria-hidden="true" />
      </button>
    </span>
  );
}
