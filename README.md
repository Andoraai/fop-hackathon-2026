## Getting Started

Welcome to the VS Code Java world. Here is a guideline to help you get started to write Java code in Visual Studio Code.

## Folder Structure

The workspace contains two folders by default, where:

- `src`: the folder to maintain sources
- `lib`: the folder to maintain dependencies

Meanwhile, the compiled output files will be generated in the `bin` folder by default.

> If you want to customize the folder structure, open `.vscode/settings.json` and update the related settings there.

## Dependency Management

The `JAVA PROJECTS` view allows you to manage your dependencies. More details can be found [here](https://github.com/microsoft/vscode-java-dependency#manage-dependencies).

----------------------------------------------------------------

# HopIn UM
WIX1002 Fundamentals of Programming Hackathon Project by team Software Assassins.

## Concept
A campus travel planner that encourages students to cut down on single-occupancy car trips by offering empty carpool seats to other students. The app focuses on reducing the amount of greenhouse gas emissions and build a strong community within the university.

## Features
- Trip Posting: Drivers post their upcoming trips on the app for other users to join.
- Private Messages: Signed-in demo accounts can start one-to-one conversations through the Messages tab. Replying to a ride post opens a tagged draft in the driver's chat, which the user sends manually. Conversations
are saved locally and are not real-time or available across devices. The Messages icon marks unread conversations.
- Accounts: Matric numbers and usernames (case-insensitively) are unique; matric numbers are exactly eight digits. Faculty is chosen from a
fixed University of Malaya dropdown.
- Notifications: A bell shows unread message and seat-booking notifications and marks them read when opened.
- Ride Requests: Passengers request a seat, and the driver approves or declines each request. Approved passengers
appear on the ride details page and can leave with confirmation; each account can have up to two pending or approved rides.
- Ride Cancellation: Ride owners can remove their posts and review pending requests and approved passengers.
Older ride files without an account owner can still be viewed, but must be reposted to accept requests.
- Cost & Carbon Split Calculator: automatically splits estimated petrol/toll costs among riders and calculates exact CO2 saved
per person compared to driving solo.
- AI Assistant: Answers commute questions and searches locally saved rides through ILMU's `ilmu-glm-5.3` model. The weekly sustainability report
is a future feature and is not implemented.

## Run the local demo

With a JDK installed, run `run.bat` from the project folder (or double-click it). Type `start` in its terminal to
open the app in your browser at `http://127.0.0.1:8765/`, then type `close` to stop the server. Add your ILMU key to `ILMU_API_KEY=` in the project `.env` file to use the AI assistant.

## Project Info

The demo stores all data locally under `src\data`: matric-number accounts and the active login are in `userProfile`,
each ride post is in its own `ridePosts\<id>.txt` file, each user's seat bookings are in
`userRideDetails\<matric>\`, conversations and read markers are in `messages`, and account notifications are in
`notifications`. Ride search and vehicle filtering run in the browser.
Demo login checks only the matric number and has no password, so it is not suitable for real accounts.

Ride search and ride-post forms offer up to five matching UM and Kuala Lumpur location suggestions, including KK1–KK13.
Ride search orders posts by the nearest upcoming pickup time.

The assistant ranks up to 25 upcoming rides by words that overlap the question, skipping the ride list for simple greetings.
It uses ILMU's OpenAI-compatible Chat Completions API and defaults to `ilmu-glm-5.3`. Create an API key from
[ILMU Console > API Keys](https://console.ilmu.ai/dashboard/keys); the key is shown once. The model is available through
ILMU's pay-as-you-go API and usage may incur charges. `ILMU_MODEL` is optional; omit it to use the default, or set it to
`ilmu-mini-v3.3` for the lower-cost general-purpose model.
The Java server reads configuration from its environment first and then the project `.env` file; `.env` is ignored by
Git. Keep the key out of source code and use a newly rotated key if one has been shared elsewhere.

For ride-search questions, HopIn sends the question and up to 25 available rides (ID, pickup, destination, date/time,
vehicle, seat count, and status). It does not send profile data, driver names, or ride notes, and it does not save chat
history. Requests include ILMU's `X-ILMU-No-Capture: true` header, which opts out of prompt/response content storage;
ILMU still records usage metadata. The API key is read by the Java server and is never placed in the frontend or data
files. Do not paste the key into source code or commit it. if the key is missing,
the rest of the local demo still runs and the assistant reports a configuration error. The separate weekly
sustainability report is not implemented.

Run the assistant's offline response/privacy checks without an API key:

```powershell
javac -Xlint:all -cp bin -d bin tests\AssistantServiceTest.java
java -ea -cp bin AssistantServiceTest
javac -Xlint:all -cp bin -d bin tests\AccountMessagingTest.java
java -ea -cp bin AccountMessagingTest
```
