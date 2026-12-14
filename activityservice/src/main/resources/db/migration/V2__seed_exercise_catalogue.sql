-- Reference data is a migration too: every environment gets the same catalogue, in the
-- same version as the code that reads it.
INSERT INTO exercises (name, muscle_group, equipment) VALUES
    ('Back Squat',            'LEGS',      'BARBELL'),
    ('Front Squat',           'LEGS',      'BARBELL'),
    ('Romanian Deadlift',     'LEGS',      'BARBELL'),
    ('Deadlift',              'BACK',      'BARBELL'),
    ('Bench Press',           'CHEST',     'BARBELL'),
    ('Incline Dumbbell Press','CHEST',     'DUMBBELL'),
    ('Overhead Press',        'SHOULDERS', 'BARBELL'),
    ('Lateral Raise',         'SHOULDERS', 'DUMBBELL'),
    ('Pull-up',               'BACK',      'BODYWEIGHT'),
    ('Barbell Row',           'BACK',      'BARBELL'),
    ('Lat Pulldown',          'BACK',      'CABLE'),
    ('Hip Thrust',            'GLUTES',    'BARBELL'),
    ('Walking Lunge',         'LEGS',      'DUMBBELL'),
    ('Biceps Curl',           'ARMS',      'DUMBBELL'),
    ('Triceps Pushdown',      'ARMS',      'CABLE'),
    ('Plank',                 'CORE',      'BODYWEIGHT'),
    ('Hanging Leg Raise',     'CORE',      'BODYWEIGHT'),
    ('Kettlebell Swing',      'FULL_BODY', 'KETTLEBELL'),
    ('Burpee',                'FULL_BODY', 'BODYWEIGHT'),
    ('Push-up',               'CHEST',     'BODYWEIGHT');
