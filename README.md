# MiniProject
The check in reminder works by checking current class and its time window. If it's between 15 before the end of a class and every 5 minutes after until 5 minutes after the end of the class.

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
## TODO
- An end of day reminder to trigger at 10:00 PM telling the user what classes they have missed and prompting them to use web check in


# How to run it
From the root of the project, run `./gradlew run`
