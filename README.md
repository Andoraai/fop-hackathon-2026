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
- Public Chatroom: App users are able to message in a public chatroom to communicate or request for any trips.
- Seat Booking & Cancellation: Passengers book an open seat, which adds their account into the ride's passenger list 
and updates the seat counter.
- Cost & Carbon Split Calculator: automatically splits estimated petrol/toll costs among riders and calculates exact CO2 saved
per person compared to driving solo.
- AI Feature: Creates a weekly analysis and generates a personalized weekly sustainability report. The AI Assistant can also be
used to search for a ride through chat.

## Java backend and Android bridge

The Java backend core exposes JSON methods for profile and ride operations. It stores records as text files in the private
directory supplied to `App` (the Android app should pass `getFilesDir()`).

```powershell
javac -Xlint:all -d bin src\*.java
```

The HTML expects an Android WebView bridge named `HopIn` with `getProfileJson()`, `saveProfile(name)`, `getRidesJson()`, and
`createRideJson(vehicle, pickup, destination, date, time, seats, luggage, note)`. The Android `@JavascriptInterface` adapter
and APK project setup are deferred; chat and the AI assistant are not connected.
