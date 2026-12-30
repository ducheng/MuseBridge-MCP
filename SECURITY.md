# Security Policy & Self-Hosting Guidelines

1. **Never commit `.env`, `BuiltInConfig.java`, or pre-built `.apk` files containing your personal `PHONE_KEY`.**
   If you plan to publish public GitHub Releases of the APK, build it with an **empty** `PHONE_KEY` so users configure their own key in the app's Advanced Settings instead of sharing a baked-in credential.
2. **Use distinct, high-entropy keys** (`openssl rand -hex 32`) for `PHONE_KEY` and `MCP_KEY`.
3. **Restrict authorized apps on the phone** to non-sensitive utilities and consumer apps. Banking, payment, authenticator, messaging, and system settings packages are excluded by default—do not bypass this filter on untrusted setups.
4. **Rotate keys immediately** if your relay server or device credentials are ever exposed: update `/etc/musedive.env`, restart `systemd` (`systemctl restart musedive`), and update the key in your MCP client and phone app.
