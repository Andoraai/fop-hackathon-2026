# AGENTS.md

## Tech Stack

- Backend: Java only. All the program logic (classes, business rules, data storage,
file I/O and exceptions) must be written in Java. (strict)
- Frontend: HTML
- Connection: The HTML frontend must use the Java backend for all processing.

## Coding Restrictions

- No Java Collections: ArrayList, LinkedList, HashMap or any other class from the Java Collections Framework (java.util.*) must NOT be used to store objects.
- Use plain Java arrays (e.g. Student[], Course[], Product[]) with a separate integer counter variable that tracks how many elements are stored.
- Add comments that explain the important parts of the code
- Inheritance and polymorphism: Use at least one inheritance hierarchy (e.g. an abstract parent class with subclasses that override its methods). Point out when it's used to the user.
use the text below as an example:

Inheritance and Polymorphism used:
parent class RidePost
(driverUsername, numberplate, location, destination, pickup time, available seats, vehicle type, luggage)
class CarRide extends RidePost
(driverUsername, numberplate, location, destination, pickup time, available seats, luggage)
*override vehicle type to return Car
class MotorcycleRide extends RidePost
(contains driverUsername, numberplate, location, destination, pickup time)
*override luggage to return false (no luggage allowed)
*override available seats to return 1
*override vehicle type to return motorcycle

- Design your own custom exception classes for the invalid situations in your project, and throw and catch them correctly.
- All data must be saved to text files and reloaded correctly when the program restarts.
- Final result will be an APK file.


## Purpose

This workspace is used to create a hackathon project through guided AI-assisted development.

Follow the user’s current instruction exactly. Do not expand the task beyond what the user explicitly asks for.

## Stage-Gate Rule: Do Not Build Early

The user may complete setup in several separate steps, such as creating this file, installing design skills, adding reference links, or preparing materials.

During setup, you must not:

- create an implementation plan;
- create, edit, replace, or delete files;
- run a local server or perform tests;
- inspect or use attached reference materials;

Only begin planning, designing, coding, running, previewing, or testing the app when the user sends an explicit instruction to build or implement the app, such as their final ultimate prompt.


If the task is limited to AGENTS.md, a skill, plugin, configuration, or reference research, complete only that task and then stop.

## Scope Control

- Make only the changes required for the current instruction.
- Do not modify files outside the currently opened project folder.
- Do not search the user’s Desktop, Documents, Downloads, drives, or other folders unless the user explicitly asks you to access a specific location.
- Do not create extra files, dependencies, frameworks, accounts, repositories, commits, deployments, or external services unless explicitly requested.
- Do not use a planning workflow when the user requests a simple file creation or configuration task.

## When Building Is Explicitly Requested

Once the user explicitly asks to build the app:

- Read the user’s task prompt and relevant attachments first.
- Briefly state the intended design direction, then implement the work.
- Use installed skills when applicable.
- Build a polished, responsive, accessible app using factual content only.
- Keep changes focused and avoid unnecessary complexity or dependencies.
- Test the final app locally only if the user’s task explicitly includes implementation or verification.
- Fix clear errors before reporting completion.

## Quality Standards

- Maintain clean, readable, and well-structured code.
- Make layouts responsive for mobile, tablet, and desktop.
- Avoid broken links, console errors, fake functionality, placeholder content, and unfinished sections.
- Prefer lightweight, maintainable solutions over heavy libraries or complex effects.

## Confirm Before High-Impact Actions

Ask for explicit confirmation before:

- deleting or overwriting important existing work;
- installing large or unnecessary dependencies;
- pushing to GitHub or another remote repository;
- deploying or publishing a website;
- using paid services, external APIs, or credentials;
- sending messages, forms, emails, or data to third parties;
- accessing files outside the opened project folder.
