# Kruz Standalone Supabase Setup

This folder is completely isolated from any unrelated Supabase projects in your account.

## Link a **brand-new** Kruz Supabase project
1. Create a new Supabase project named `kruz-prod` in the Supabase dashboard.
2. Link and push the migration:
   ```bash
   supabase link --project-ref <NEW_KRUZ_PROJECT_REF>
   supabase db push
   supabase db advisors
   ```
3. Copy **only** the publishable/anon key + project URL to clients (`web/.env`, Android `BuildConfig`, iOS `Info.plist`).
4. Keep `SUPABASE_SERVICE_ROLE_KEY` exclusively inside Railway backend environment variables.
