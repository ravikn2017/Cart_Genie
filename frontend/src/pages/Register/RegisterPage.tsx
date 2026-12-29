import { useState } from 'react';
import { Alert, Button, TextField } from '@mui/material';
import BackLink from '@/components/BackLink';
import PasswordField from '@/components/PasswordField';
import { useForm } from 'react-hook-form';
import { Link, useNavigate } from 'react-router-dom';
import { getErrorMessage, useAuth } from '@/hooks/useAuth';
import type { RegisterRequest } from '@/types/auth';
import { notifyMoneyMoved } from '@/utils/money';
import styles from '../Login/login.module.css';

/** The form also asks for the password twice. The second one is not sent. */
interface RegisterForm extends RegisterRequest {
  confirmPassword: string;
}

/** The sign-up form. New accounts are always customers and start with $500. */
export default function RegisterPage() {
  const navigate = useNavigate();
  const { register: registerAccount } = useAuth();
  const [submitError, setSubmitError] = useState('');
  const {
    register,
    handleSubmit,
    watch,
    formState: { errors, isSubmitting },
  } = useForm<RegisterForm>({
    defaultValues: { email: '', password: '', confirmPassword: '', name: '' },
  });

  const onSubmit = handleSubmit(async (values) => {
    setSubmitError('');
    try {
      await registerAccount({ email: values.email, password: values.password, name: values.name });
      // The signup credit just arrived, so refresh any balance on screen.
      notifyMoneyMoved();
      navigate('/catalog');
    } catch (error) {
      setSubmitError(getErrorMessage(error));
    }
  });

  return (
    <main className={styles.page}>
      <section className={styles.story}>
        <p className={styles.kicker}>New customer</p>
        <h1>A balance of $500, already on the books.</h1>
        <p>Registration opens a customer account and moves $500 from the opening float. The role is always customer.</p>
      </section>
      <section className={styles.panel}>
        <BackLink />
        <h2>Create an account</h2>
        {submitError ? <Alert severity="error">{submitError}</Alert> : null}
        <form className={styles.form} onSubmit={onSubmit} noValidate>
          <TextField
            label="Name"
            autoComplete="name"
            error={Boolean(errors.name)}
            helperText={errors.name?.message}
            {...register('name', { required: 'Name is required' })}
          />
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
            autoComplete="new-password"
            error={Boolean(errors.password)}
            helperText={errors.password?.message}
            {...register('password', {
              required: 'Password is required',
              minLength: { value: 8, message: 'Use at least 8 characters' },
            })}
          />
          <PasswordField
            label="Confirm password"
            autoComplete="new-password"
            error={Boolean(errors.confirmPassword)}
            helperText={errors.confirmPassword?.message}
            {...register('confirmPassword', {
              required: 'Confirm your password',
              validate: (value) => value === watch('password') || 'Passwords do not match',
            })}
          />
          <Button type="submit" variant="contained" size="large" disabled={isSubmitting}>
            {isSubmitting ? 'Creating…' : 'Create account'}
          </Button>
        </form>
        <p className={styles.footer}>
          Already registered? <Link to="/login">Sign in</Link>
        </p>
        <p className={styles.legal}>
          © 2027 CartGenie. All rights reserved. Support: support@cartgenie.local
        </p>
      </section>
    </main>
  );
}
