> This file extends [../common/development-workflow.md](../common/development-workflow.md) and [../common/security.md](../common/security.md) with Mattaatta specific engineering rules.

# Mattaatta - Engineering Rules

## Development principles
- Follow Spec-Driven Development.
- Analyze before implementing.
- Never modify unrelated modules.
- Preserve existing functionality.
- Avoid duplicate business logic.

## Architecture
- Use Kotlin.
- Follow MVVM architecture.
- Keep UI separate from business logic.
- Use Repository pattern.
- Use Room/SQLite for local persistence.
- Use coroutines for asynchronous operations.

## Quality assurance
- Write unit tests before major refactoring.
- Run relevant tests after every implementation.
- Run Gradle build before considering a task complete.
- Never ignore compilation errors.
- Verify database migrations.

## Security
- Never hardcode passwords, PINs or API secrets.
- Protect sensitive financial information.
- Validate all payment notifications.
- Maintain audit logs for financial operations.

## Workflow
1. Understand the requirement.
2. Inspect existing implementation.
3. Identify dependencies and risks.
4. Propose an implementation plan.
5. Write or update tests.
6. Implement the solution.
7. Run tests and build.
8. Report modified files and remaining issues.
