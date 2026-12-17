import { useEffect, useRef, useState } from 'react';

const clientId = String(import.meta.env.VITE_GOOGLE_CLIENT_ID || '').trim();
let scriptPromise;

function loadGoogleScript() {
  if (window.google?.accounts?.id) return Promise.resolve();
  if (!scriptPromise) {
    scriptPromise = new Promise((resolve, reject) => {
      const script = document.createElement('script');
      script.src = 'https://accounts.google.com/gsi/client';
      script.async = true;
      script.defer = true;
      script.onload = resolve;
      script.onerror = () => reject(new Error('Không tải được đăng nhập Google. Vui lòng thử lại.'));
      document.head.appendChild(script);
    }).catch((error) => {
      scriptPromise = undefined;
      throw error;
    });
  }
  return scriptPromise;
}

export default function GoogleSignInButton({ onCredential, isLoading }) {
  const buttonRef = useRef(null);
  const callbackRef = useRef(onCredential);
  const loadingRef = useRef(isLoading);
  const [error, setError] = useState('');

  useEffect(() => {
    callbackRef.current = onCredential;
    loadingRef.current = isLoading;
  }, [onCredential, isLoading]);

  useEffect(() => {
    if (!clientId) return undefined;
    let cancelled = false;
    loadGoogleScript()
      .then(() => {
        if (cancelled || !buttonRef.current) return;
        window.google.accounts.id.initialize({
          client_id: clientId,
          callback: ({ credential }) => {
            if (credential && !loadingRef.current) callbackRef.current(credential);
          },
          auto_select: false,
        });
        window.google.accounts.id.renderButton(buttonRef.current, {
          type: 'standard', theme: 'outline', size: 'large',
          text: 'signin_with', shape: 'rectangular',
          width: Math.min(400, buttonRef.current.clientWidth || 400),
        });
      })
      .catch((loadError) => {
        if (!cancelled) setError(loadError.message);
      });
    return () => { cancelled = true; };
  }, []);

  if (!clientId) {
    return <p className="login-google-unavailable">Đăng nhập Google chưa được cấu hình.</p>;
  }
  return (
    <div className="login-google-container">
      <div ref={buttonRef} className="login-google-rendered" aria-label="Đăng nhập bằng Google" />
      {error && <p className="login-field-error" role="alert">{error}</p>}
    </div>
  );
}
