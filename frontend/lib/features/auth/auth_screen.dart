import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/supabase_auth_service.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

class AuthScreen extends StatefulWidget {
  const AuthScreen({super.key});

  @override
  State<AuthScreen> createState() => _AuthScreenState();
}

class _AuthScreenState extends State<AuthScreen> {
  final _emailController = TextEditingController();
  final _passwordController = TextEditingController();
  final _nameController = TextEditingController();
  bool _isSignUp = false;
  bool _busy = false;
  String? _error;
  String? _info;

  @override
  void dispose() {
    _emailController.dispose();
    _passwordController.dispose();
    _nameController.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final state = context.read<AppState>();
    final auth = state.authService;
    if (auth == null) {
      setState(() => _error = 'Authentication service is not configured.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
      _info = null;
    });
    try {
      if (_isSignUp) {
        final session = await auth.signUp(
          email: _emailController.text,
          password: _passwordController.text,
          displayName: _nameController.text,
        );
        if (session != null) {
          state.setAuthSession(session);
          await state.loadPreferences();
          if (mounted) Navigator.of(context).pop(true);
          return;
        }
        setState(() => _info = 'Account created. Check your email to confirm, then sign in.');
      } else {
        final session = await auth.signIn(
          email: _emailController.text,
          password: _passwordController.text,
        );
        state.setAuthSession(session);
        await state.loadPreferences();
        if (mounted) Navigator.of(context).pop(true);
        return;
      }
    } on AuthException catch (e) {
      setState(() => _error = e.message);
    } catch (e) {
      setState(() => _error = 'Authentication failed: $e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(_isSignUp ? 'Create Account' : 'Sign In')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.xl),
        children: [
          Text(
            _isSignUp ? 'Join CrickBro' : 'Welcome back to CrickBro',
            style: Theme.of(context).textTheme.headlineSmall,
          ),
          const SizedBox(height: CrickSpacing.sm),
          Text(
            'Sign in to save preferences, create private matches, join fan chat, and post reels.',
            style: Theme.of(context).textTheme.bodyMedium,
          ),
          const SizedBox(height: CrickSpacing.xl),
          if (_isSignUp) ...[
            TextField(
              controller: _nameController,
              decoration: const InputDecoration(labelText: 'Display name'),
            ),
            const SizedBox(height: CrickSpacing.md),
          ],
          TextField(
            controller: _emailController,
            keyboardType: TextInputType.emailAddress,
            decoration: const InputDecoration(labelText: 'Email'),
          ),
          const SizedBox(height: CrickSpacing.md),
          TextField(
            controller: _passwordController,
            obscureText: true,
            decoration: const InputDecoration(labelText: 'Password'),
          ),
          const SizedBox(height: CrickSpacing.lg),
          if (_error != null) ...[
            Text(_error!, style: const TextStyle(color: CrickColors.crimson)),
            const SizedBox(height: CrickSpacing.md),
          ],
          if (_info != null) ...[
            Text(_info!, style: const TextStyle(color: CrickColors.positive)),
            const SizedBox(height: CrickSpacing.md),
          ],
          ElevatedButton(
            onPressed: _busy ? null : _submit,
            child: _busy
                ? const SizedBox(height: 18, width: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : Text(_isSignUp ? 'Create Account' : 'Sign In'),
          ),
          const SizedBox(height: CrickSpacing.md),
          TextButton(
            onPressed: _busy ? null : () => setState(() => _isSignUp = !_isSignUp),
            child: Text(_isSignUp ? 'Already have an account? Sign In' : 'Need an account? Create one'),
          ),
        ],
      ),
    );
  }
}
