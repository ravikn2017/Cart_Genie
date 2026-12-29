import { useState } from 'react';
import { Alert, Button, TextField } from '@mui/material';
import BackLink from '@/components/BackLink';
import PasswordField from '@/components/PasswordField';
import { useForm } from 'react-hook-form';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { getErrorMessage, useAuth } from '@/hooks/useAuth';
import type { LoginRequest } from '@/types/auth';
import styles from './login.module.css';

/** The sign-in form. After signing in, users return to the page they came from. */
export default function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const { login } = useAuth();
  const [submitError, setSubmitError] = useState('');
  // Set by ProtectedRoute and by the add-to-cart buttons.
  const from = (location.state as { from?: string } | null)?.from ?? '/catalog';
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<LoginRequest>({ defaultValues: { email: '', password: '' } });

  const onSubmit = handleSubmit(async (values) => {
    setSubmitError('');
    try {
      await login(values);
      navigate(from);
    } catch (error) {
      setSubmitError(getErrorMessage(error));
    }
  });

  return (
    <main className={styles.page}>
      <section className={styles.story}>
        <p className={styles.kicker}>CartGenie</p>
        <h1>Welcome back to the desk.</h1>
        <p>Sign in to your cart, orders, and the $500 shop balance.</p>
        <div className={styles.hint}>
          <p>On this machine</p>
          <p>admin@cartgenie.local / admin123</p>
          <p>manager@cartgenie.local / manager123</p>
        </div>
      </section>
      <section className={styles.panel}>
        <BackLink />
        <h2>Sign in</h2>
        {submitError ? <Alert severity="error">{submitError}</Alert> : null}
        <form className={styles.form} onSubmit={onSubmit} noValidate>
          <TextField
            label="Email"
            type="email"
            autoComplete="email"
            error={Boolean(errors.email)}
            helperText={errors.email?.message}
            {...register('email', {
              required: 'Email is required',
              pattern: { value: /^[^\s@]+@[^\s@]+\.[^\s@]+$/, message: 'Enter a valid email address' },
            })}
          />
          <PasswordField
            label="Password"
            autoComplete="current-password"
            error={Boolean(errors.password)}
            helperText={errors.password?.message}
            {...register('password', { required: 'Password is required' })}
          />
          <Button type="submit" variant="contained" size="large" disabled={isSubmitting}>
            {isSubmitting ? 'Signing in…' : 'Sign in'}
          </Button>
        </form>
        <p className={styles.footer}>
          New here? <Link to="/register">Create an account</Link>
        </p>
        <p className={styles.legal}>
          © 2027 CartGenie. All rights reserved. Support: support@cartgenie.local
        </p>
      </section>
    </main>
  );
}
