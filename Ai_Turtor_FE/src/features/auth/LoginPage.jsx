import { useEffect, useRef } from 'react';
import LoginAuthCard from './components/LoginAuthCard';
import AmbientLight from '../../components/common/AmbientLight';
import { useAuthForm } from './hooks/useAuthForm';

function LoginPage({ onLoginSuccess, triggerToast }) {
  const authForm = useAuthForm({ onLoginSuccess, triggerToast });
  const pageRef = useRef(null);

  useEffect(() => {
    if (typeof pageRef.current?.scrollTo === 'function') {
      pageRef.current.scrollTo({ top: 0, behavior: 'auto' });
    } else if (pageRef.current) {
      pageRef.current.scrollTop = 0;
    }
  }, []);

  return (
    <main ref={pageRef} className="login-page has-ambient-light">
      <AmbientLight variant="login" fixed />
      <div className="login-shell">
        <LoginAuthCard {...authForm} />
      </div>
    </main>
  );
}

export default LoginPage;
