# Contributing to Bazar.com

## 1. Project Collaboration

Bazar.com is a Distributed and Operating Systems (DOS) lab project developed by a two-member team. We aim to maintain understandable code, clear documentation, and an organized development history.

Both team members can contribute to any part of the project.

## 2. Technology Stack

The project uses the following technologies:

- **Next.js:** Provides the graphical user interface (GUI) for user interactions.
- **Java (Spark Java):** Implements the frontend server and REST API communication.
- **Java Backend Services:** Implement the Catalog and Order services.
- **SQLite:** Provides persistent data storage.
- **Docker:** Supports containerization and distributed deployment.
- **Git & GitHub:** Support version control and team collaboration.

The system components are developed independently and communicate through HTTP REST APIs using JSON.

## 3. Branching Strategy

- `main` is the project's stable integration branch.
- **All changes**, including small documentation fixes, must be proposed through a Pull Request (PR). Do not commit or push directly to `main`.
- Create a short-lived branch from the latest `main` for each focused change.
- Use descriptive branch names, for example:
  - `feature/catalog-service`
  - `feature/book-search`
  - `fix/purchase-error`
  - `docs/system-design`
  - `chore/project-setup`

## 4. Commit Messages

Use short, meaningful commit messages, preferably in this format:

`type(scope): description`

Examples:
- `feat(catalog): implement book search by topic`
- `fix(order): reject out-of-stock purchases`
- `docs: describe service architecture`
- `test(catalog): add query tests`
- `chore: update project configuration`

Common types: `feat` (feature), `fix` (bug fix), `docs` (documentation), `test` (tests), `refactor` (internal improvement), and `chore` (maintenance).

Make multiple focused commits during development rather than one large final commit, as required by the lab.

## 5. Pull Request Workflow

1. Update your local `main` branch.
2. Create a new branch for the task.
3. Implement the change and run relevant tests.
4. Commit with descriptive messages and push your branch.
5. Open a PR targeting `main`. Describe what changed and how it was tested.
6. Check the PR diff and test results before merging.
7. **Self-merge is allowed after testing.** Review by the other team member is optional, but encouraged for changes affecting multiple services.
8. Update your local `main` after merging and delete the completed feature branch when appropriate.

No change should bypass a PR, including README or configuration updates.

## 6. Testing Before Merge

Before merging:
- Confirm the modified functionality works.
- Exercise affected REST endpoints, where applicable.
- Check that existing relevant behavior still works.
- Verify inter-service communication when a change touches more than one service.
- Record useful test output for the lab submission.

Testing tools and commands will be documented once the implementation stack is selected.

## 7. API and Architecture Changes

Communicate changes that may affect the other team member **before implementation**, including:
- REST endpoint paths or HTTP methods
- JSON request/response fields
- Service boundaries and responsibilities
- Persistent data structure changes
- Docker networking or shared configuration

Update the relevant API/design documentation alongside the code. Self-merge is still permitted after testing and coordination.

## 8. Documentation and Deliverables

Keep the README current with setup and run instructions. Place the required design report and captured program output in `docs/` as directed by Lab 1. Document known limitations, trade-offs, and important design choices.

## 9. Shared Responsibility

Both team members share responsibility for implementing requirements, testing, debugging, documentation, and maintaining a clear Git history. Task ownership can change as the project develops.

These guidelines are intentionally lightweight and may be revised through a Pull Request as the project evolves.
