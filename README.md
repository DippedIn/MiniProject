# MiniProject
This mini project aims to reimagine the check in feature of the UniLeeds app in order to help students never miss a class and be able to spot their current classes. 

The app will mark a current class in red color telling the student "this class has not been checked in to yet", if they never check in, they will recieve a notification 15, 10, 5 minutes before the end of the class, until they check in. Once checked in, the current class will turn green and after the end of the class, the class will turn grey. Upcoming classes will be colored light blue.

At the end of each day, at 20:00 PM, the student will receive a notification telling them to use the web check in form, if and only if, they missed a class.

# Features so far
- A notification to remind the student to check in every 15, 10, 5 minutes before the end of a class.
  - If the user checks in, the reminder will not trigger.
  - If the user hasn't checked in, the class' color will be red, signaling that this class needs to be checked in to.
  - Once checked in, the class' color turns green
- A timetable view that shows clearly what are the previous, current, and up next classes are.
  - Grey -> previous class
  - Red -> current class that hasn't been checked in to
  - Green -> current class that has been checked in to
  - Light blue -> next class
- An end of day reminder to trigger at 20:00 telling the user what classes they have missed and prompting them to use the web check in
  - Lists each class missed with its start and end time
  - Guides user to online check in form if not already checked in
  - If student has checked into every class, no reminder is shown

# How to run it
From the root of the project, run `./gradlew run` 
Then head to `127.0.0.1:8080` or `localhost:8080` to see it running

The app without checking in
![Picture of the app running.](app_image.png)

The app showing a notification to check in 15 minutes before the end of the current class
![Check in notification](image.png)

The app after checkin in to a class
![Checked in to current class](image-1.png)
